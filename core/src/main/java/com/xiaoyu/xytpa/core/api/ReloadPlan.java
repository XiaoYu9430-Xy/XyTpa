package com.xiaoyu.xytpa.core.api;

/**
 * 一次数据重载的待提交计划。准备阶段只读取和校验，不修改现有数据；
 * 只有整个重载事务都被接受后，调用方才会调用 {@link #commit()}。
 */
public final class ReloadPlan {
   private final ReloadResult result;
   private final Runnable commitAction;

   private ReloadPlan(ReloadResult result, Runnable commitAction) {
      this.result = result;
      this.commitAction = commitAction;
   }

   public static ReloadPlan failure(ReloadResult result) {
      return new ReloadPlan(result, () -> { });
   }

   public static ReloadPlan success(Runnable commitAction) {
      return new ReloadPlan(ReloadResult.SUCCESS, commitAction);
   }

   public ReloadResult result() {
      return this.result;
   }

   public boolean success() {
      return this.result.success();
   }

   public void commit() {
      if (this.result.success()) {
         this.commitAction.run();
      }
   }
}
