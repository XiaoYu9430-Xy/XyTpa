package com.xiaoyu.xytpa.core.data.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 单个后台线程负责把数据落盘。
 *
 * <p>原来命令（如设置家、返回）在主线程里直接序列化并写文件，磁盘一慢就卡整个服务器 tick。
 * 现在改成：主线程只负责把内存数据序列化成字符串（这一刻的数据才是一致的），真正的文件写操作丢给这个后台线程。
 * 用单线程是有意的——写入顺序和调用顺序一致，后写的不会先落地。
 * 写线程在整个 JVM 生命周期内复用，服务端重启时不会创建第二个写线程与旧线程并发写文件。</p>
 */
public final class AsyncSaver {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");
   private static final Object POOL_LOCK = new Object();
   private static final ThreadLocal<Long> WAIT_DEADLINE = new ThreadLocal<>();
   private static ExecutorService pool = newExecutor();

   private AsyncSaver() {
   }

   private static ExecutorService newExecutor() {
      return Executors.newSingleThreadExecutor(runnable -> {
         Thread thread = new Thread(runnable, "xy_tpa-io");
         thread.setDaemon(true);
         return thread;
      });
   }

   private static ExecutorService currentPool() {
      synchronized (POOL_LOCK) {
         return pool;
      }
   }

   /** 提交一个落盘任务，异常在这里被吞掉并记日志，绝不影响服务器主线程。 */
   public static boolean submit(String what, Runnable task) {
      ExecutorService current = currentPool();
      if (current.isShutdown()) {
         LOGGER.error("异步保存 {} 被跳过：写入线程已关闭", what);
         return false;
      }
      try {
         current.execute(() -> {
            try {
               task.run();
            } catch (Throwable t) {
               LOGGER.error("异步保存 {} 失败", what, t);
            }
         });
         return true;
      } catch (RejectedExecutionException e) {
         LOGGER.error("提交异步保存 {} 失败", what, e);
         return false;
      }
   }

   /**
    * 把任务提交到唯一写者队列并等待完成。用于同步保存（关服、/xytpa set save、/xytpa set reload），
    * 确保它排在此前所有异步保存之后，而不是和它们并发写文件。
    */
   public static boolean submitAndWait(String what, Callable<Boolean> task, long timeoutMillis) {
      ExecutorService current = currentPool();
      if (current.isShutdown()) {
         LOGGER.error("同步保存 {} 被跳过：写入线程已关闭", what);
         return false;
      }
      Future<Boolean> future;
      try {
         future = current.submit(() -> {
            try {
               return Boolean.TRUE.equals(task.call());
            } catch (Throwable t) {
               LOGGER.error("同步保存 {} 失败", what, t);
               return false;
            }
         });
      } catch (RejectedExecutionException e) {
         LOGGER.error("提交同步保存 {} 失败", what, e);
         return false;
      }

      try {
         long wait = remainingBudgetMillis(timeoutMillis);
         if (wait <= 0L) {
            LOGGER.error("同步保存 {} 放弃等待：等待预算已用完", what);
            return false;
         }
         return Boolean.TRUE.equals(future.get(wait, TimeUnit.MILLISECONDS));
      } catch (TimeoutException e) {
         // 不能取消：任务可能还没开始执行，取消会让最终快照永久丢失；让它继续排在写者队列里执行。
         LOGGER.error("同步保存 {} 超时（{} ms），任务仍会继续执行", what, timeoutMillis);
         return false;
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         LOGGER.error("等待同步保存 {} 被中断", what, e);
         return false;
      } catch (ExecutionException e) {
         LOGGER.error("同步保存 {} 失败", what, e.getCause());
         return false;
      }
   }

   /** 等待此前提交的所有任务执行完（关服或切换数据路径前调用）；超时返回 false。 */
   public static boolean flush(long timeoutMillis) {
      ExecutorService current = currentPool();
      if (current.isShutdown()) {
         return false;
      }
      Future<?> barrier;
      try {
         barrier = current.submit(() -> {
         });
      } catch (RejectedExecutionException e) {
         LOGGER.error("提交异步保存等待屏障失败", e);
         return false;
      }
      try {
         long wait = remainingBudgetMillis(timeoutMillis);
         if (wait <= 0L) {
            LOGGER.error("等待异步保存完成放弃：等待预算已用完");
            return false;
         }
         barrier.get(wait, TimeUnit.MILLISECONDS);
         return true;
      } catch (TimeoutException e) {
         barrier.cancel(false);
         LOGGER.error("等待异步保存完成超时（{} ms）", timeoutMillis);
         return false;
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         LOGGER.error("等待异步保存完成被中断", e);
         return false;
      } catch (ExecutionException e) {
         LOGGER.error("等待异步保存完成失败", e.getCause());
         return false;
      }
   }

   /** 限制本轮命令/重载所有同步等待的总时长，避免逐个 Store 累加冻结主线程。 */
   public static void beginBudget(long budgetMillis) {
      WAIT_DEADLINE.set(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budgetMillis));
   }

   public static void clearBudget() {
      WAIT_DEADLINE.remove();
   }

   private static long remainingBudgetMillis(long timeoutMillis) {
      Long deadline = WAIT_DEADLINE.get();
      if (deadline == null) {
         return timeoutMillis;
      }
      long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
      return Math.min(timeoutMillis, Math.max(0L, remaining));
   }

   /** 服务端启动时等待此前所有写入完成，最多等待 timeoutMillis，超时返回 false 让启动继续。 */
   public static boolean flushUntilDone(String what, long timeoutMillis) {
      ExecutorService current = currentPool();
      if (current.isShutdown()) {
         LOGGER.error("等待 {} 时写入线程已关闭", what);
         return false;
      }
      Future<?> barrier;
      try {
         barrier = current.submit(() -> {
         });
      } catch (RejectedExecutionException e) {
         LOGGER.error("提交 {} 等待屏障失败", what, e);
         return false;
      }
      try {
         long wait = remainingBudgetMillis(timeoutMillis);
         if (wait <= 0L) {
            LOGGER.error("等待 {} 放弃等待：等待预算已用完", what);
            return false;
         }
         barrier.get(wait, TimeUnit.MILLISECONDS);
         return true;
      } catch (TimeoutException e) {
         barrier.cancel(false);
         LOGGER.error("等待 {} 超时（{} ms），剩余写入仍会继续", what, timeoutMillis);
         return false;
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         LOGGER.error("等待 {} 被中断", what, e);
         return false;
      } catch (ExecutionException e) {
         LOGGER.error("等待 {} 失败", what, e.getCause());
         return false;
      }
   }

}
