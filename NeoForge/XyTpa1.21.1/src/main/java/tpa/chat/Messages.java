package tpa.chat;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

/**
 * 消息发送出口：本地化查找、模板替换、请求消息前缀、控制台反馈与静默忽略。
 * 前缀只用于玩家间传送请求消息，其他聊天消息默认不带前缀。
 */
public final class Messages {
   private static final int PREFIX_START_COLOR = 0x56CCF2;
   private static final int PREFIX_END_COLOR = 0xB06CFF;
   private static volatile String prefix = "[XyTpa]";

   private Messages() {
   }

   /** 配置加载/重载后同步前缀；空字符串表示不使用前缀。 */
   public static void setPrefix(String newPrefix) {
      prefix = newPrefix == null ? "" : newPrefix.trim();
   }

   public static String tr(ServerPlayer player, String key) {
      return Translations.tr(player, key);
   }

   public static String tr(ServerPlayer player, String key, Object... args) {
      return Translations.tr(player, key, args);
   }

   /** 请求消息专用的渐变前缀；按字符从浅蓝渐变到紫色，内容里的颜色样式保留。 */
   private static Component prefixed(Component message) {
      String current = prefix;
      if (current.isEmpty()) {
         return message;
      }
      return gradient(current + " ").append(message);
   }

   private static MutableComponent gradient(String text) {
      MutableComponent result = Component.empty();
      if (text.isEmpty()) {
         return result;
      }
      int codePoints = text.codePointCount(0, text.length());
      int index = 0;
      for (int offset = 0; offset < text.length(); offset += Character.charCount(text.codePointAt(offset))) {
         int codePoint = text.codePointAt(offset);
         double progress = codePoints <= 1 ? 0.0 : (double) index / (codePoints - 1);
         int color = interpolateColor(PREFIX_START_COLOR, PREFIX_END_COLOR, progress);
         result.append(Component.literal(new String(Character.toChars(codePoint)))
            .withStyle(style -> style.withColor(TextColor.fromRgb(color))));
         index++;
      }
      return result;
   }

   private static int interpolateColor(int start, int end, double progress) {
      int red = interpolate((start >> 16) & 0xFF, (end >> 16) & 0xFF, progress);
      int green = interpolate((start >> 8) & 0xFF, (end >> 8) & 0xFF, progress);
      int blue = interpolate(start & 0xFF, end & 0xFF, progress);
      return (red << 16) | (green << 8) | blue;
   }

   private static int interpolate(int start, int end, double progress) {
      return (int)Math.round(start + (end - start) * progress);
   }

   /** 本地化反馈：玩家按自己的语言显示模板，控制台打印中英双语（控制台没有客户端语言可查）。 */
   public static void feedback(CommandSourceStack source, String key, String consoleText) {
      ServerPlayer player = source.getPlayer();
      if (player != null) {
         sendKey(player, key);
      } else {
         source.sendSuccess(() -> Component.literal(consoleText).withStyle(ChatFormatting.GREEN), true);
      }
   }

   /** 带格式参数的反馈：玩家使用本地化模板，控制台对 consoleText 做同样的替换。 */
   public static void feedback(CommandSourceStack source, String key, String consoleText, Object... args) {
      ServerPlayer player = source.getPlayer();
      if (player != null) {
         sendKey(player, key, args);
      } else {
         source.sendSuccess(() -> Component.literal(format(consoleText, args)).withStyle(ChatFormatting.GREEN), true);
      }
   }

   /** 只给玩家发普通消息（控制台调用时静默忽略），不加前缀。 */
   public static void send(ServerPlayer player, Component component) {
      if (player != null) {
         player.sendSystemMessage(component);
      }
   }

   /** 只用于玩家间传送请求消息，给请求通知加上渐变前缀。 */
   public static void sendRequest(ServerPlayer player, Component component) {
      if (player != null) {
         player.sendSystemMessage(prefixed(component));
      }
   }

   /** 用玩家的语言发一条模板消息（会做 %s 替换，参数个数不匹配时不抛异常）。 */
   public static void sendKey(ServerPlayer player, String key, Object... args) {
      if (player == null) {
         return;
      }

      send(player, Component.literal(format(tr(player, key), args)));
   }

   /** 控制台帮助等纯文本输出；使用英文语言文件，不硬编码在代码里。 */
   public static void sendConsole(CommandSourceStack source, String key) {
      String text = Translations.tr(null, key);
      source.sendSuccess(() -> Component.literal(text), false);
   }

   private static String format(String template, Object... args) {
      try {
         return args == null || args.length == 0 ? template : String.format(Locale.ROOT, template, args);
      } catch (Exception e) {
         return template;
      }
   }
}
