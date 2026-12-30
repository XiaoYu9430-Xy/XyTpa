package tpa.command;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission.HasCommandLevel;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionProviderCheck;
import tpa.adapter.ServerPlayerAdapter;
import com.xiaoyu.xytpa.core.api.PlayerView;
import tpa.chat.ChatComponents;

/**
 * 命令层公共支持：只允许玩家的入口校验与命令权限谓词。
 */
final class CommandSupport {
   /** 仅 OP 权限等级 4 可用的命令树 requires 谓词。 */
   static final PermissionProviderCheck<CommandSourceStack> REQUIRES_OWNERS =
      Commands.hasPermission(new PermissionCheck.Require(new HasCommandLevel(PermissionLevel.OWNERS)));

   private CommandSupport() {
   }

   /** 取当前玩家；控制台 / 命令方块调用时发送统一提示并返回 null。 */
   static ServerPlayer playerOrNull(CommandSourceStack source) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(ChatComponents.playerOnly());
      }
      return player;
   }

   /** 取当前玩家并包装为 PlayerView；控制台 / 命令方块调用时发送统一提示并返回 null。 */
   static PlayerView playerViewOrNull(CommandSourceStack source) {
      ServerPlayer player = playerOrNull(source);
      return player == null ? null : new ServerPlayerAdapter(player);
   }
}
