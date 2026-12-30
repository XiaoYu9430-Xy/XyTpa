package com.xiaoyu.xytpa.core.request;

import com.xiaoyu.xytpa.core.api.RequestCreationResult;
import com.xiaoyu.xytpa.core.api.RequestService;
import com.xiaoyu.xytpa.core.config.TpaConfig;
import com.xiaoyu.xytpa.core.data.RequestStore;
import com.xiaoyu.xytpa.core.data.model.TpaRequest;
import com.xiaoyu.xytpa.core.util.MonotonicClock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 待处理的传送请求表。
 *
 * <p>支持“无参接受”（取该玩家最近收到的一条请求）、同一个人重复 /xytpa tpa 同一个目标时用新请求替换旧请求、
 * 过期扫描由 {@link RequestExpiry} 每秒触发一次。</p>
 */
public class RequestServiceImpl implements RequestService {
   private final RequestStore store;
   private final Supplier<TpaConfig> config;
   /** 仅由服务端主线程访问（请求创建/过期清理/玩家退出清理均在主线程）。 */
   private final Map<UUID, Long> lastRequestAt = new HashMap<>();

   public RequestServiceImpl(RequestStore store, Supplier<TpaConfig> config) {
      this.store = store;
      this.config = config;
   }

   /**
     * 建立请求。
     *
     * @return 创建结果；目标已满、发起人已满或冷却中都会返回对应原因
     */
   @Override
   public RequestCreationResult createRequest(UUID requester, UUID target, boolean isTpaHere, String requestId) {
      TpaConfig current = this.config.get();
      long now = MonotonicClock.nowMillis();
      this.removeExpired(now, current);

      if (current.requestCooldownSeconds > 0) {
         Long last = this.lastRequestAt.get(requester);
         if (last != null && now - last < current.requestCooldownSeconds * 1000L) {
            return RequestCreationResult.COOLDOWN;
         }
      }

      TpaRequest sameTargetRequest = null;
      int otherRequestersForTarget = 0;
      for (TpaRequest existing : this.store.values()) {
         if (!existing.target.equals(target)) {
            continue;
         }

         if (existing.requester.equals(requester)) {
            sameTargetRequest = existing;
         } else {
            otherRequestersForTarget++;
         }
      }

      if (otherRequestersForTarget >= current.maxPendingRequestsPerTarget) {
         return RequestCreationResult.TARGET_LIMIT;
      }

      int requesterPending = this.countRequestsByRequester(requester, target);
      if (requesterPending >= current.maxPendingRequestsPerRequester) {
         return RequestCreationResult.REQUESTER_LIMIT;
      }

      // 同一个人重复请求同一个目标：旧的那条换成新的（时间重新计时，按钮里的 ID 也换成新的）
      if (sameTargetRequest != null) {
         this.store.remove(sameTargetRequest.requestId);
      }

      this.store.put(requestId, new TpaRequest(requester, target, isTpaHere, requestId));
      this.lastRequestAt.put(requester, now);
      return RequestCreationResult.SUCCESS;
   }

   @Override
   public int getRemainingRequestCooldownSeconds(UUID requester) {
      TpaConfig current = this.config.get();
      if (current.requestCooldownSeconds <= 0) {
         return 0;
      }
      Long last = this.lastRequestAt.get(requester);
      if (last == null) {
         return 0;
      }
      long remainingMillis = last + current.requestCooldownSeconds * 1000L - MonotonicClock.nowMillis();
      if (remainingMillis <= 0) {
         return 0;
      }
      return (int)Math.max(1L, (remainingMillis + 999L) / 1000L);
   }

   /** 该发起人当前挂着几条请求（排除指定目标，用于“重复发给同一个人”这种替换场景）。 */
   @Override
   public int countRequestsByRequester(UUID requester, UUID exceptTarget) {
      int count = 0;
      for (TpaRequest request : this.store.values()) {
         if (request.requester.equals(requester) && !request.target.equals(exceptTarget)) {
            count++;
         }
      }

      return count;
   }

   @Override
   public TpaRequest getRequest(String requestId) {
      TpaRequest request = this.store.get(requestId);
      if (request == null) {
         return null;
      }
      if (this.isExpired(request, MonotonicClock.nowMillis(),
         this.config.get().requestTimeoutSeconds * 1000L)) {
         this.store.remove(requestId);
         return null;
      }
      return request;
   }

   /** 该玩家收到的最新的待处理请求，没有则返回 null。 */
   @Override
   public TpaRequest getLatestRequestForTarget(UUID target) {
      TpaRequest latest = null;
      long now = MonotonicClock.nowMillis();
      long timeoutMillis = this.config.get().requestTimeoutSeconds * 1000L;
      for (TpaRequest request : this.store.values()) {
         if (!request.target.equals(target) || this.isExpired(request, now, timeoutMillis)) {
            continue;
         }

         if (latest == null || request.timestamp > latest.timestamp) {
            latest = request;
         }
      }

      return latest;
   }

   @Override
   public TpaRequest removeRequest(String requestId) {
      return this.store.remove(requestId);
   }

   @Override
   public TpaRequest claimRequest(String requestId) {
      // 直接原子地移除，保证同一个请求只能被一个调用方取走
      TpaRequest request = this.store.remove(requestId);
      if (request == null) {
         return null;
      }
      if (this.isExpired(request, MonotonicClock.nowMillis(),
         this.config.get().requestTimeoutSeconds * 1000L)) {
         return null;
      }
      return request;
   }

   /** 有没有需要扫描的请求；空表时让 tick 钩子直接早退。 */
   @Override
   public boolean hasPendingRequests() {
      return !this.store.isEmpty();
   }

   /** 清理过期请求，并把过期的请求交给回调去通知双方。 */
   @Override
   public void cleanupExpiredRequests(Consumer<TpaRequest> handler) {
      if (this.store.isEmpty()) {
         return;
      }

      long now = MonotonicClock.nowMillis();
      long timeoutMillis = this.config.get().requestTimeoutSeconds * 1000L;
      List<String> expired = new ArrayList<>();
      for (TpaRequest request : this.store.values()) {
         if (now - request.timestamp > timeoutMillis) {
            expired.add(request.requestId);
            handler.accept(request);
         }
      }

      for (String requestId : expired) {
         this.store.remove(requestId);
      }
   }

   @Override
   public void clear() {
      this.store.clear();
      this.lastRequestAt.clear();
   }

   /** 玩家退出时只清理已过期的请求冷却记录；未过期的保留，避免退服重进绕过冷却。 */
   @Override
   public void clearRequesterState(UUID requester) {
      if (requester == null) {
         return;
      }
      long now = MonotonicClock.nowMillis();
      long cooldownMillis = (long)this.config.get().requestCooldownSeconds * 1000L;
      this.lastRequestAt.computeIfPresent(requester,
         (id, recorded) -> now - recorded >= cooldownMillis ? null : recorded);
   }

   private void removeExpired(long now, TpaConfig current) {
      if (this.store.isEmpty()) {
         return;
      }
      long timeoutMillis = current.requestTimeoutSeconds * 1000L;
      List<String> expired = new ArrayList<>();
      for (TpaRequest request : this.store.values()) {
         if (now - request.timestamp > timeoutMillis) {
            expired.add(request.requestId);
         }
      }
      for (String requestId : expired) {
         this.store.remove(requestId);
      }
   }

   private boolean isExpired(TpaRequest request, long now, long timeoutMillis) {
      return now - request.timestamp > timeoutMillis;
   }
}
