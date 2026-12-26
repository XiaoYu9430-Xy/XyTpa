package tpa.command;

import net.minecraft.server.permissions.Permission.HasCommandLevel;
import net.minecraft.server.permissions.PermissionLevel;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import tpa.adapter.ServerPlayerAdapter;
import tpa.api.LandmarkService;
import tpa.api.PlayerView;
import tpa.chat.ChatButtons;
import tpa.chat.ChatClickCommands;
import tpa.chat.ChatComponents;
import tpa.chat.Messages;

import java.util.List;

/**
 * 地标子命令，挂在 {@code /xytpa} 根命令下：全服共享，只有 OP 权限等级 4 能创建/删除。
 */
public class LandmarkCommand {
   private final LandmarkService landmarkService;

   public final SuggestionProvider<CommandSourceStack> landmarkSuggestions;

   public LandmarkCommand(LandmarkService landmarkService) {
      this.landmarkService = landmarkService;
      this.landmarkSuggestions = (context, builder) -> {
         for (String name : this.landmarkService.getLandmarkNamesForTabComplete(builder.getRemaining())) {
            builder.suggest(name);
         }

         return builder.buildFuture();
      };
   }

   /** {@code /xytpa landmark [名称]}；不带名称时列出现有地标。 */
   public LiteralArgumentBuilder<CommandSourceStack> landmarkSubcommand() {
      return Commands.literal("landmark")
         .executes(context -> executeListLandmarks(context.getSource()))
         .then(
            Commands.argument(CommandArgs.NAME, StringArgumentType.greedyString())
               .suggests(this.landmarkSuggestions)
               .executes(context -> executeTeleportLandmark(context.getSource(), StringArgumentType.getString(context, CommandArgs.NAME)))
         );
   }

   /** {@code /xytpa set landmark <名称>}（OP 权限等级 4） */
   public LiteralArgumentBuilder<CommandSourceStack> setSubcommand() {
      return Commands.literal("landmark")
         .requires(source -> source.permissions().hasPermission(new HasCommandLevel(PermissionLevel.OWNERS)))
         .then(
            Commands.argument(CommandArgs.NAME, StringArgumentType.greedyString())
               .suggests(this.landmarkSuggestions)
               .executes(context -> executeSetLandmark(context.getSource(), StringArgumentType.getString(context, CommandArgs.NAME)))
         );
   }

   /** {@code /xytpa del landmark <名称>}（OP 权限等级 4） */
   public LiteralArgumentBuilder<CommandSourceStack> deleteSubcommand() {
      return Commands.literal("landmark")
         .requires(source -> source.permissions().hasPermission(new HasCommandLevel(PermissionLevel.OWNERS)))
         .then(
            Commands.argument(CommandArgs.NAME, StringArgumentType.greedyString())
               .suggests(this.landmarkSuggestions)
               .executes(context -> executeDelLandmark(context.getSource(), StringArgumentType.getString(context, CommandArgs.NAME)))
         );
   }

   /** {@code /xytpa list landmarks} */
   public LiteralArgumentBuilder<CommandSourceStack> listSubcommand() {
      return Commands.literal("landmarks").executes(context -> executeListLandmarks(context.getSource()));
   }

   private int executeTeleportLandmark(CommandSourceStack source, String landmarkName) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(ChatComponents.playerOnly());
         return 0;
      }

      PlayerView wrapped = new ServerPlayerAdapter(player);
      return this.landmarkService.teleportLandmark(wrapped, landmarkName) ? 1 : 0;
   }

   private int executeSetLandmark(CommandSourceStack source, String landmarkName) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(ChatComponents.playerOnly());
         return 0;
      }

      PlayerView wrapped = new ServerPlayerAdapter(player);
      return this.landmarkService.setLandmark(wrapped, landmarkName) ? 1 : 0;
   }

   private int executeDelLandmark(CommandSourceStack source, String landmarkName) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(ChatComponents.playerOnly());
         return 0;
      }

      PlayerView wrapped = new ServerPlayerAdapter(player);
      return this.landmarkService.deleteLandmark(wrapped, landmarkName) ? 1 : 0;
   }

   /** 标题 + 可点击的地标名 + 提示。 */
   private int executeListLandmarks(CommandSourceStack source) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(ChatComponents.playerOnly());
         return 0;
      }

      PlayerView wrapped = new ServerPlayerAdapter(player);
      List<String> landmarks = this.landmarkService.getLandmarkNames();
      if (landmarks.isEmpty()) {
         wrapped.sendMessage("tpamod.landmarks.empty");
         return 0;
      }

      int max = this.landmarkService.getMaxLandmarks();
      MutableComponent title = Component.literal("")
         .append(ChatComponents.text(Messages.tr(player, "tpamod.landmarks.title"), ChatFormatting.GOLD))
         .append(Component.literal(" " + this.landmarkService.getLandmarkCount() + "/" + max).withStyle(ChatFormatting.GRAY));
      Messages.send(player, title);

      MutableComponent line = Component.literal("");
      for (int i = 0; i < landmarks.size(); i++) {
         String name = landmarks.get(i);
         if (i > 0) {
            line.append(Component.literal(" "));
         }

         line.append(ChatButtons.runChip(player, name, ChatClickCommands.landmark(name), "tpamod.landmarks.chip_hover", name));
      }

      Messages.send(player, line);
      wrapped.sendMessage("tpamod.landmarks.hint");
      return 1;
   }
}
