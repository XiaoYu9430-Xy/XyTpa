package com.xiaoyu.xytpa.core.api;

/**
 * 管理员重载数据文件的结果；失败时携带语言键，供命令反馈指出具体失败对象与原因。
 */
public enum ReloadResult {
   SUCCESS(null),
   INVALID_PATH("tpamod.command.reload_reason.invalid_path"),
   MISSING_FILE("tpamod.command.reload_reason.missing_file"),
   ASYNC_FLUSH_TIMEOUT("tpamod.command.reload_reason.flush_timeout"),
   OLD_SAVE_FAILED("tpamod.command.reload_reason.old_save_failed"),
   LOAD_FAILED("tpamod.command.reload_reason.load_failed");

   private final String messageKey;

   ReloadResult(String messageKey) {
      this.messageKey = messageKey;
   }

   public boolean success() {
      return this == SUCCESS;
   }

   public String messageKey() {
      return this.messageKey;
   }
}
