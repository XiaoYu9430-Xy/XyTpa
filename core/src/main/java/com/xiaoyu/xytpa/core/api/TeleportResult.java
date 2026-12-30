package com.xiaoyu.xytpa.core.api;

public record TeleportResult(boolean success, TeleportFailure failure, int remainingSeconds) {
   public static TeleportResult ok() {
      return new TeleportResult(true, null, 0);
   }

   public static TeleportResult fail(TeleportFailure failure) {
      return new TeleportResult(false, failure, 0);
   }

   public static TeleportResult fail(TeleportFailure failure, int remainingSeconds) {
      return new TeleportResult(false, failure, Math.max(0, remainingSeconds));
   }
}
