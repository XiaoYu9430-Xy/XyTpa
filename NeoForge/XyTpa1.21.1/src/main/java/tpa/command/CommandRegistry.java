package tpa.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import com.xiaoyu.xytpa.core.api.BackService;
import com.xiaoyu.xytpa.core.api.HomeService;
import com.xiaoyu.xytpa.core.api.LandmarkService;
import com.xiaoyu.xytpa.core.api.RequestService;
import com.xiaoyu.xytpa.core.api.RequestPreferenceService;
import com.xiaoyu.xytpa.core.api.TeleportService;
import com.xiaoyu.xytpa.core.config.ConfigLoader;

import java.util.function.Supplier;

/** 由入口统一装配并注册全部命令；唯一根命令是 {@code /xytpa}。 */
public final class CommandRegistry {
   private final RequestService requestService;
   private final HomeService homeService;
   private final LandmarkService landmarkService;
   private final BackService backService;
   private final RequestPreferenceService requestPreferenceService;
   private final Supplier<TeleportService> teleportService;
   private final ConfigLoader configLoader;

   public CommandRegistry(RequestService requestService, HomeService homeService,
                           LandmarkService landmarkService, BackService backService,
                           RequestPreferenceService requestPreferenceService,
                           Supplier<TeleportService> teleportService, ConfigLoader configLoader) {
      this.requestService = requestService;
      this.homeService = homeService;
      this.landmarkService = landmarkService;
      this.backService = backService;
      this.requestPreferenceService = requestPreferenceService;
      this.teleportService = teleportService;
      this.configLoader = configLoader;
   }

   public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      HomeCommand homeCommand = new HomeCommand(this.homeService);
      LandmarkCommand landmarkCommand = new LandmarkCommand(this.landmarkService);
      TpaCommand tpaCommand = new TpaCommand(this.requestService, this.requestPreferenceService,
         this.teleportService, this.configLoader);
      BackCommand backCommand = new BackCommand(this.backService);
      GroupCommand groupCommand = new GroupCommand(homeCommand, landmarkCommand, this.homeService,
         this.landmarkService, this.backService, this.requestPreferenceService, this.configLoader);
      ConfigCommand configCommand = new ConfigCommand(this.configLoader, this.homeService, this.landmarkService);

      LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("xytpa")
         .executes(context -> tpaCommand.showHelp(context.getSource()));
      root.then(silent(tpaCommand.helpSubcommand()));
      root.then(silent(tpaCommand.tpaSubcommand()));
      root.then(silent(tpaCommand.tpahereSubcommand()));
      root.then(silent(tpaCommand.tpAcceptSubcommand()));
      root.then(silent(tpaCommand.tpRejectSubcommand()));
      root.then(silent(tpaCommand.ignoreSubcommand()));
      root.then(silent(tpaCommand.unignoreSubcommand()));
      root.then(silent(tpaCommand.ignoreListSubcommand()));
      root.then(silent(homeCommand.homeSubcommand()));
      root.then(silent(landmarkCommand.landmarkSubcommand()));
      root.then(silent(groupCommand.setSubcommand()));
      root.then(silent(groupCommand.deleteSubcommand()));
      root.then(silent(groupCommand.listSubcommand()));
      root.then(silent(configCommand.configSubcommand()));
      root.then(silent(backCommand.backSubcommand()));
      root.then(silent(backCommand.backDeathSubcommand()));
      root.then(silent(backCommand.deathBackSubcommand()));
      root.then(silent(backCommand.clearBackSubcommand()));
      dispatcher.register(root);
   }

   private static CommandNode<CommandSourceStack> silent(LiteralArgumentBuilder<CommandSourceStack> builder) {
      return new SilentLiteralNode(builder.build());
   }
}
