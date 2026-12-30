package tpa.event;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import tpa.adapter.ServerPlayerAdapter;
import com.xiaoyu.xytpa.core.api.BackService;

import java.util.UUID;
import java.util.function.Consumer;

/** 玩家死亡、退出与重生：取消未完成的传送倒计时，并在死亡时记录死亡点。 */
public final class PlayerDeathListener {
   private PlayerDeathListener() {
   }

   public static void register(BackService backService, Consumer<UUID> cancelPendingTeleport,
                               Consumer<UUID> clearPlayerState) {
      ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
         if (entity instanceof ServerPlayer player) {
            UUID playerId = player.getUUID();
            cancelPendingTeleport.accept(playerId);
            backService.recordDeathPoint(new ServerPlayerAdapter(player));
            backService.clearPreTeleport(playerId);
         }
      });

      ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
         UUID playerId = handler.player.getUUID();
         server.execute(() -> clearPlayerState.accept(playerId));
      });

      ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
         cancelPendingTeleport.accept(oldPlayer.getUUID());
         cancelPendingTeleport.accept(newPlayer.getUUID());
      });
   }
}
