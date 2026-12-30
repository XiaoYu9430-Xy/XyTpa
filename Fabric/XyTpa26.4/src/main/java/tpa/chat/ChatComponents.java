package tpa.chat;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import com.xiaoyu.xytpa.core.util.NameValidator;

import java.util.List;
import java.util.function.Function;

/**
 * 消息组件与点击按钮的统一构造。
 */
public final class ChatComponents {
   /** 控制台 / 命令方块执行"只允许玩家"的命令时的统一提示（控制台没有客户端语言，所以中英双语写死）。 */
   private static final String PLAYER_ONLY_TEXT = "只有玩家可以使用这个命令（Only players can use this command）";

   private ChatComponents() {
   }

   /** 带颜色的普通文本。 */
   public static Component text(String content, ChatFormatting color) {
      return Component.literal(content).withStyle(color);
   }

   /** 灰色说明文本。 */
   public static Component gray(String content) {
      return text(content, ChatFormatting.GRAY);
   }

   /** 只允许玩家执行的命令被控制台调用时返回的提示。 */
   public static Component playerOnly() {
      return Component.literal(PLAYER_ONLY_TEXT).withStyle(ChatFormatting.RED);
   }

   /** 帮助页分组标题（金色），单独一行。 */
   public static Component helpHeader(ServerPlayer player, String titleKey) {
      return text(Translations.tr(player, titleKey), ChatFormatting.GOLD);
   }

   /** 一行可点击名字列表；手改数据文件带出的非法名字只显示灰色文本，不生成可点击按钮。 */
   public static Component nameChips(ServerPlayer player, List<String> names, String hoverKey,
                                     Function<String, String> clickCommand) {
      MutableComponent line = Component.literal("");
      for (int i = 0; i < names.size(); i++) {
         String name = names.get(i);
         if (i > 0) {
            line.append(Component.literal(" "));
         }

         if (NameValidator.isValid(name)) {
            line.append(ChatButtons.runChip(player, name, clickCommand.apply(name), hoverKey, name));
         } else {
            line.append(gray(name));
         }
      }
      return line;
   }

   /** 帮助页一行：灰色编号 + 可点击命令块，悬停显示说明与点击提示。 */
   public static Component helpEntry(ServerPlayer player, int index, String label, String fillCommand,
                                     String hoverKey) {
      return helpEntryWithHover(player, index, label, fillCommand, Translations.tr(player, hoverKey));
   }

   /** 同上，悬停说明由调用方提供，可包含换行。 */
   public static Component helpEntryWithHover(ServerPlayer player, int index, String label, String fillCommand,
                                              String hoverText) {
      MutableComponent hover = Component.literal(hoverText).withStyle(ChatFormatting.GRAY)
         .append(Component.literal("\n"))
         .append(gray(Translations.tr(player, "tpamod.help.hint")));
      return Component.literal("  " + index + ". ").withStyle(ChatFormatting.GRAY)
         .append(ChatButtons.chip(player, label, fillCommand, hover));
   }
}
