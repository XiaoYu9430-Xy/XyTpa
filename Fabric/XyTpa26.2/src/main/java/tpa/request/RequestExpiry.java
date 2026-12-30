package tpa.request;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import tpa.adapter.ServerPlayerAdapter;
import com.xiaoyu.xytpa.core.api.PlayerView;
import com.xiaoyu.xytpa.core.api.RequestService;

/**
 * 请求过期扫描：每 20 tick（1 秒）检查一次，空表直接早退。
 */
public final class RequestExpiry {
   private final RequestService requestService;
   private int tickCounter;

   public RequestExpiry(RequestService requestService) {
      this.requestService = requestService;
   }

   public void onServerTick(MinecraftServer server) {
      // 每秒扫一次；没有待处理请求时直接返回，避免每 tick 遍历整张表
      if (++this.tickCounter % 20 != 0 || !this.requestService.hasPendingRequests()) {
         return;
      }

      this.requestService.cleanupExpiredRequests(request -> {
         PlayerView requester = wrap(server.getPlayerList().getPlayer(request.requester));
         if (requester != null) {
            requester.sendMessage("tpamod.tpa.request_expired");
         }

         PlayerView target = wrap(server.getPlayerList().getPlayer(request.target));
         if (target != null) {
            target.sendMessage("tpamod.tpa.request_expired");
         }
      });
   }

   private static PlayerView wrap(ServerPlayer player) {
      return player == null ? null : new ServerPlayerAdapter(player);
   }
}
