package com.xiaoyu.xytpa.core.command;

/**
 * 点击事件里携带的命令文本，集中放在一处。
 */
public final class ChatClickCommands {
   private ChatClickCommands() {
   }

   public static String tpAccept(String requestId) {
      return "/xytpa tpaccept " + requestId;
   }

   public static String tpReject(String requestId) {
      return "/xytpa tpreject " + requestId;
   }

   public static String home(String name) {
      return "/xytpa home " + name;
   }

   public static String landmark(String name) {
      return "/xytpa landmark " + name;
   }
}
