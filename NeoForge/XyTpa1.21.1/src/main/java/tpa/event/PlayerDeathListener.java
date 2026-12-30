package tpa.event;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import tpa.adapter.ServerPlayerAdapter;
import com.xiaoyu.xytpa.core.api.BackService;

/** 玩家死亡、退出与重生：取消仍在进行的传送倒计时，并在真实死亡时记录死亡点。 */
public final class PlayerDeathListener {
   private PlayerDeathListener() {
   }

   public static void register(BackService backService, java.util.function.Consumer<java.util.UUID> cancelPendingTeleport,
                               java.util.function.Consumer<java.util.UUID> clearPlayerState) {
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDeathEvent.class, event -> {
         if (!event.isCanceled() && event.getEntity() instanceof ServerPlayer player) {
            java.util.UUID playerId = player.getUUID();
            cancelPendingTeleport.accept(playerId);
            backService.recordDeathPoint(new ServerPlayerAdapter(player));
            backService.clearPreTeleport(playerId);
         }
      });

      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PlayerEvent.PlayerLoggedOutEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            clearPlayerState.accept(player.getUUID());
         }
      });

      // 死亡事件被其他模组取消时，重生的玩家也不能再被旧倒计时传送。
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PlayerEvent.PlayerRespawnEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            cancelPendingTeleport.accept(player.getUUID());
         }
      });
   }
}
