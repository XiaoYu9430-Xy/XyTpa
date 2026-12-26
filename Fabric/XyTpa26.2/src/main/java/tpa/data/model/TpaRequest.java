package tpa.data.model;

import java.util.UUID;

public class TpaRequest {
   public final UUID requester;
   public final UUID target;
   public long timestamp;
   public final boolean isTpaHere;
   public final String requestId;

   public TpaRequest(UUID requester, UUID target, boolean isTpaHere, String requestId) {
      this.requester = requester;
      this.target = target;
      this.timestamp = System.currentTimeMillis();
      this.isTpaHere = isTpaHere;
      this.requestId = requestId;
   }
}
