package tpa.chat;

import com.xiaoyu.xytpa.core.command.ChatClickCommands;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Objects;

/**
 * 传送请求消息：一行里是「谁 + 想做什么 + 接受按钮 + 拒绝按钮 + 有效期」。
 */
public final class RequestMessageBuilder {
   private RequestMessageBuilder() {
   }

   public static Component create(ServerPlayer requester, ServerPlayer target, boolean isTpaHere, String requestId, int timeoutSeconds) {
      String requesterName = Objects.requireNonNull(requester.getDisplayName()).getString();
      String actionKey = isTpaHere ? "tpamod.tpa.message.tpahere" : "tpamod.tpa.message.tpa";
      String action;
      try {
         action = String.format(Translations.tr(target, actionKey), requesterName);
      } catch (Exception e) {
         action = requesterName + " " + Translations.tr(target, actionKey);
      }

      return Component.literal("")
         .append(Component.literal(action).withStyle(ChatFormatting.YELLOW))
         .append(Component.literal("  "))
         .append(ChatButtons.runButton(Translations.tr(target, "tpamod.tpa.button.accept"), ChatFormatting.GREEN,
            ChatClickCommands.tpAccept(requestId), Translations.tr(target, "tpamod.tpa.button.accept.hover")))
         .append(Component.literal(" "))
         .append(ChatButtons.runButton(Translations.tr(target, "tpamod.tpa.button.reject"), ChatFormatting.RED,
            ChatClickCommands.tpReject(requestId), Translations.tr(target, "tpamod.tpa.button.reject.hover")))
         .append(Component.literal("  "))
         .append(ChatComponents.gray(Translations.tr(target, "tpamod.tpa.valid_for", timeoutSeconds)));
   }
}
