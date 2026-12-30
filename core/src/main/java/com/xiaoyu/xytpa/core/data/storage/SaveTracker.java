package com.xiaoyu.xytpa.core.data.storage;

import java.util.concurrent.atomic.AtomicBoolean;

/** 保存状态跟踪：写入成功才推进已保存版本，失败保留脏标记。 */
public final class SaveTracker {
   private long version;
   private long completedVersion;
   private int pending;

   public synchronized SaveAttempt begin() {
      long attemptVersion = ++this.version;
      this.pending++;
      return new SaveAttempt(this, attemptVersion);
   }

   public synchronized void markDirty() {
      this.version++;
   }

   public synchronized boolean isDirty() {
      return this.completedVersion < this.version;
   }

   public synchronized boolean hasPending() {
      return this.pending > 0;
   }

   public synchronized void reset() {
      if (this.pending == 0) {
         this.completedVersion = this.version;
      }
   }

   private synchronized void finish(long attemptVersion, boolean success) {
      if (this.pending > 0) {
         this.pending--;
      }
      if (success && attemptVersion > this.completedVersion) {
         this.completedVersion = attemptVersion;
      }
   }

   public static final class SaveAttempt {
      private final SaveTracker tracker;
      private final long version;
      private final AtomicBoolean finished = new AtomicBoolean(false);

      private SaveAttempt(SaveTracker tracker, long version) {
         this.tracker = tracker;
         this.version = version;
      }

      public void success() {
         if (this.finished.compareAndSet(false, true)) {
            this.tracker.finish(this.version, true);
         }
      }

      public void failure() {
         if (this.finished.compareAndSet(false, true)) {
            this.tracker.finish(this.version, false);
         }
      }
   }
}
