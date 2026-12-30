package com.xiaoyu.xytpa.core.data;

import com.xiaoyu.xytpa.core.data.model.TpaRequest;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 待处理的传送请求表（纯内存，不落盘）。 */
public class RequestStore {
   private final Map<String, TpaRequest> pendingRequests = new ConcurrentHashMap<>();

   public Collection<TpaRequest> values() {
      return this.pendingRequests.values();
   }

   public TpaRequest get(String requestId) {
      return this.pendingRequests.get(requestId);
   }

   public void put(String requestId, TpaRequest request) {
      this.pendingRequests.put(requestId, request);
   }

   public TpaRequest remove(String requestId) {
      return this.pendingRequests.remove(requestId);
   }

   public boolean isEmpty() {
      return this.pendingRequests.isEmpty();
   }

   public void clear() {
      this.pendingRequests.clear();
   }
}
