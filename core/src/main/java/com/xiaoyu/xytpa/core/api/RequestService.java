package com.xiaoyu.xytpa.core.api;

import com.xiaoyu.xytpa.core.data.model.TpaRequest;

import java.util.UUID;
import java.util.function.Consumer;

public interface RequestService {
   RequestCreationResult createRequest(UUID requester, UUID target, boolean isTpaHere, String requestId);

   /**
    * 发起人发送请求的剩余冷却秒数。
    *
    * @return 不在冷却中时返回 0，否则返回向上取整的剩余秒数（至少 1）
    */
   int getRemainingRequestCooldownSeconds(UUID requester);

   int countRequestsByRequester(UUID requester, UUID exceptTarget);

   TpaRequest getRequest(String requestId);

   TpaRequest getLatestRequestForTarget(UUID target);

   TpaRequest removeRequest(String requestId);

   /**
    * 接受请求时将其从待处理表中取出并锁定。
    *
    * @return 被取出的请求；不存在时返回 {@code null}
    */
   TpaRequest claimRequest(String requestId);

   boolean hasPendingRequests();

   void cleanupExpiredRequests(Consumer<TpaRequest> handler);

   /** 清空全部待处理请求（关服时做生命周期清理）。 */
   void clear();

   /** 玩家退出时清理其请求冷却记录。 */
   void clearRequesterState(UUID requester);
}
