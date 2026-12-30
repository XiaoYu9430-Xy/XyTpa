package com.xiaoyu.xytpa.core.util;

import java.util.concurrent.TimeUnit;

/**
 * 单调递增的毫秒时钟，只用于计算时间差（请求过期、请求冷却）。
 * 不受系统时钟调整、NTP 校时影响，不能当作 wall-clock 时间展示给玩家。
 */
public final class MonotonicClock {
   private MonotonicClock() {
   }

   public static long nowMillis() {
      return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
   }
}
