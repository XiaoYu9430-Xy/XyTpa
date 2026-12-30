package com.xiaoyu.xytpa.core.data.model;

import com.xiaoyu.xytpa.core.util.MonotonicClock;

import java.util.UUID;

public class TpaRequest {
   public final UUID requester;
   public final UUID target;
   /** 创建时刻，来自单调时钟，只用于比较先后与计算过期，不是 wall-clock 时间。 */
   public long timestamp;
   public final boolean isTpaHere;
   public final String requestId;

   public TpaRequest(UUID requester, UUID target, boolean isTpaHere, String requestId) {
      this.requester = requester;
      this.target = target;
      this.timestamp = MonotonicClock.nowMillis();
      this.isTpaHere = isTpaHere;
      this.requestId = requestId;
   }
}
