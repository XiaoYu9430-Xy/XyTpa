package tpa.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import tpa.adapter.ServerPlayerAdapter;
import tpa.api.BackService;
import tpa.api.PlayerView;
import tpa.chat.ChatComponents;

import java.util.function.Function;

/**
 * 回退子命令，挂在 {@code /xytpa} 根命令下：{@code /xytpa back}、{@code /xytpa backdeath}
 * （别名 {@code /xytpa deathback}）、{@code /xytpa clearback}。
 */
public class BackCommand {
   private final BackService backService;

   public BackCommand(BackService backService) {
      this.backService = backService;
   }

   /** {@code /xytpa back} */
   public LiteralArgumentBuilder<CommandSourceStack> backSubcommand() {
      return Commands.literal("back")
         .executes(context -> execute(context, view -> this.backService.teleportToPreTeleport(view)));
   }

   /** {@code /xytpa backdeath} */
   public LiteralArgumentBuilder<CommandSourceStack> backDeathSubcommand() {
      return Commands.literal("backdeath")
         .executes(context -> execute(context, view -> this.backService.teleportToDeathPoint(view)));
   }

   /** {@code /xytpa deathback}（backdeath 的别名） */
   public LiteralArgumentBuilder<CommandSourceStack> deathBackSubcommand() {
      return Commands.literal("deathback")
         .executes(context -> execute(context, view -> this.backService.teleportToDeathPoint(view)));
   }

   /** {@code /xytpa clearback} */
   public LiteralArgumentBuilder<CommandSourceStack> clearBackSubcommand() {
      return Commands.literal("clearback")
         .executes(context -> execute(context, view -> this.backService.clearDeathPoint(view)));
   }

   private int execute(CommandContext<CommandSourceStack> context, Function<PlayerView, Boolean> action) {
      ServerPlayer player = context.getSource().getPlayer();
      if (player == null) {
         context.getSource().sendFailure(ChatComponents.playerOnly());
         return 0;
      }

      PlayerView wrapped = new ServerPlayerAdapter(player);
      return action.apply(wrapped) ? 1 : 0;
   }
}
