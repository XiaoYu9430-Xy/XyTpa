package tpa.command;

import net.minecraft.server.permissions.Permission.HasCommandLevel;
import net.minecraft.server.permissions.PermissionLevel;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import tpa.api.BackService;
import tpa.api.HomeService;
import tpa.api.LandmarkService;
import tpa.api.RequestPreferenceService;
import tpa.api.ReloadPlan;
import tpa.chat.Messages;
import tpa.config.ConfigLoader;
import tpa.data.storage.AsyncSaver;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /xytpa set}、{@code /xytpa del}、{@code /xytpa list} 三个分组的构建方法，
 * home / landmark 等子节点由对应命令类提供构建方法。
 */
public class GroupCommand {
   private final HomeCommand homeCommand;
   private final LandmarkCommand landmarkCommand;
   private final HomeService homeService;
   private final LandmarkService landmarkService;
   private final BackService backService;
   private final RequestPreferenceService requestPreferenceService;
   private final ConfigLoader configLoader;

   public GroupCommand(HomeCommand homeCommand, LandmarkCommand landmarkCommand,
                        HomeService homeService, LandmarkService landmarkService, BackService backService,
                        RequestPreferenceService requestPreferenceService, ConfigLoader configLoader) {
      this.homeCommand = homeCommand;
      this.landmarkCommand = landmarkCommand;
      this.homeService = homeService;
      this.landmarkService = landmarkService;
      this.backService = backService;
      this.requestPreferenceService = requestPreferenceService;
      this.configLoader = configLoader;
   }

   /** {@code /xytpa set ...} */
   public LiteralArgumentBuilder<CommandSourceStack> setSubcommand() {
      return Commands.literal("set")
         .then(this.homeCommand.setSubcommand())
         .then(this.landmarkCommand.setSubcommand())
         .then(
            Commands.literal("reload")
               .requires(source -> source.permissions().hasPermission(new HasCommandLevel(PermissionLevel.OWNERS)))
               .executes(context -> runReload(context))
         )
         .then(
            Commands.literal("save")
               .requires(source -> source.permissions().hasPermission(new HasCommandLevel(PermissionLevel.OWNERS)))
               .executes(context -> runSave(context))
         );
   }

   /** {@code /xytpa del ...} */
   public LiteralArgumentBuilder<CommandSourceStack> deleteSubcommand() {
      return Commands.literal("del")
         .then(this.homeCommand.deleteSubcommand())
         .then(this.landmarkCommand.deleteSubcommand());
   }

   /** {@code /xytpa list ...} */
   public LiteralArgumentBuilder<CommandSourceStack> listSubcommand() {
      return Commands.literal("list")
         .then(this.homeCommand.listSubcommand())
         .then(this.landmarkCommand.listSubcommand());
   }

   private int runReload(CommandContext<CommandSourceStack> context) {
      ConfigLoader.PreparedReload prepared = this.configLoader.prepareReload();
      if (prepared == null) {
         Messages.feedback(context.getSource(), "tpamod.command.reload_failed",
            "Reload aborted: config could not be read; no changes were applied / 重新载入已中止：配置无法读取，未应用任何更改");
         return 0;
      }

      ReloadPlan homes;
      ReloadPlan landmarks;
      AsyncSaver.beginBudget(10_000L);
      try {
         homes = this.homeService.prepareReload(prepared.config().homesDataPath);
         landmarks = this.landmarkService.prepareReload(prepared.config().landmarksDataPath);
      } finally {
         AsyncSaver.clearBudget();
      }
      if (!homes.success() || !landmarks.success()) {
         ServerPlayer player = context.getSource().getPlayer();
         String failed = ReloadSupport.describeFailures(player, homes, landmarks);
         Messages.feedback(context.getSource(), "tpamod.command.reload_partial",
            "Reload aborted; no changes were applied: %s (see logs for details)", failed);
         return 0;
      }

      if (!this.configLoader.commitReload(prepared)) {
         Messages.feedback(context.getSource(), "tpamod.command.reload_failed",
            "Reload aborted: config could not be saved; no changes were applied / 重新载入已中止：配置写入失败，未应用任何更改");
         return 0;
      }
      homes.commit();
      landmarks.commit();
      Messages.setPrefix(this.configLoader.current().chatPrefix);
      Messages.feedback(context.getSource(), "tpamod.command.reload_success",
         "配置与数据已重新载入 / Configuration and data reloaded");
      return 1;
   }

   private int runSave(CommandContext<CommandSourceStack> context) {
      this.homeService.saveHomesAsync();
      this.landmarkService.saveLandmarksAsync();
      this.backService.saveDeathPointsAsync();
      this.backService.savePreTeleportsAsync();
      this.requestPreferenceService.save();
      AsyncSaver.flush(5000L);
      boolean saved = !this.homeService.hasUnsavedData()
         && !this.landmarkService.hasUnsavedData()
         && !this.backService.hasUnsavedData()
         && !this.requestPreferenceService.hasUnsavedData();
      if (!saved) {
         Messages.feedback(context.getSource(), "tpamod.command.save_failed",
            "Data save incomplete; check logs for details / 数据保存未完全成功，请查看日志");
         return 0;
      }
      Messages.feedback(context.getSource(), "tpamod.command.save_success", "数据已保存 / Data saved");
      return 1;
   }
}
