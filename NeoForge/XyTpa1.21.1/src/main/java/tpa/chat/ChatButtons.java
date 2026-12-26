package tpa.chat;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

/**
 * 聊天栏里的可点击按钮：填入输入框（帮助/列表）与直接执行（接受/拒绝）。
 */
public final class ChatButtons {
   private ChatButtons() {
   }

   /**
    * 可点击命令块：点击后只把命令填进输入框，不立刻执行。
    * 用于帮助和列表，避免误触直接传送。
    */
   public static Component chip(ServerPlayer player, String label, String fillCommand) {
      return chip(player, label, fillCommand, ChatComponents.gray(Translations.tr(player, "tpamod.help.hint")));
   }

   /** 带自定义悬停说明的可点击命令块，第二行保留通用点击提示。 */
   public static Component chip(ServerPlayer player, String label, String fillCommand, String hoverKey) {
      MutableComponent hover = Component.literal(Translations.tr(player, hoverKey)).withStyle(ChatFormatting.GRAY)
         .append(Component.literal("\n"))
         .append(ChatComponents.gray(Translations.tr(player, "tpamod.help.hint")));
      return chip(player, label, fillCommand, hover);
   }

   /** 带自定义悬停组件的可点击命令块。 */
   public static Component chip(ServerPlayer player, String label, String fillCommand, Component hover) {
      return Component.literal(label)
         .withStyle(style -> style
            .withColor(ChatFormatting.AQUA)
            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, fillCommand))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover)));
   }

   /** 列表里的可点击条目：点击后直接执行命令（生成列表/地标列表不误触时使用）。 */
   public static Component runChip(ServerPlayer player, String label, String command, String hoverKey, Object... hoverArgs) {
      MutableComponent hover = Component.literal(Translations.tr(player, hoverKey, hoverArgs)).withStyle(ChatFormatting.GRAY);
      return Component.literal(label)
         .withStyle(style -> style
            .withColor(ChatFormatting.AQUA)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover)));
   }

   /** 直接执行的按钮（接受 / 拒绝），带悬停说明。 */
   public static Component runButton(String label, ChatFormatting color, String command, String hover) {
      return Component.literal(label)
         .withStyle(style -> style
            .withColor(color)
            .withBold(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, ChatComponents.gray(hover))));
   }
}
