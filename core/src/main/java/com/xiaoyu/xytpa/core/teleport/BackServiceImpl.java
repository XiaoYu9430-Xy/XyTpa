package com.xiaoyu.xytpa.core.teleport;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.xiaoyu.xytpa.core.api.BackService;
import com.xiaoyu.xytpa.core.api.PlayerView;
import com.xiaoyu.xytpa.core.api.TeleportMode;
import com.xiaoyu.xytpa.core.api.TeleportService;
import com.xiaoyu.xytpa.core.config.ConfigLoader;
import com.xiaoyu.xytpa.core.data.BackPointStore;
import com.xiaoyu.xytpa.core.data.DeathPointStore;
import com.xiaoyu.xytpa.core.data.model.BackPoint;
import com.xiaoyu.xytpa.core.data.model.DeathPoint;
import com.xiaoyu.xytpa.core.data.storage.LoadFailure;

import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** 死亡点与传送前位置的业务层：成功返回后清除对应记录。 */
public class BackServiceImpl implements BackService {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");

   private final DeathPointStore deathPointStore;
   private final BackPointStore backPointStore;
   private final ConfigLoader configLoader;
   private final Supplier<TeleportService> teleportService;
   private final Consumer<Runnable> mainThreadExecutor;
   private final Function<UUID, PlayerView> onlinePlayerLookup;

   public BackServiceImpl(DeathPointStore deathPointStore, BackPointStore backPointStore,
                          ConfigLoader configLoader, Supplier<TeleportService> teleportService,
                          Consumer<Runnable> mainThreadExecutor, Function<UUID, PlayerView> onlinePlayerLookup) {
      this.deathPointStore = deathPointStore;
      this.backPointStore = backPointStore;
      this.configLoader = configLoader;
      this.teleportService = teleportService;
      this.mainThreadExecutor = mainThreadExecutor;
      this.onlinePlayerLookup = onlinePlayerLookup;
   }

   public boolean relocateDeathPoints(Path deathPath) {
      return this.deathPointStore.relocate(deathPath);
   }

   public boolean relocatePreTeleports(Path preTeleportPath) {
      return this.backPointStore.relocate(preTeleportPath);
   }

   public LoadFailure deathPointLoadFailure() {
      return this.deathPointStore.loadFailure();
   }

   public LoadFailure backPointLoadFailure() {
      return this.backPointStore.loadFailure();
   }

   @Override
   public void recordDeathPoint(PlayerView player) {
      if (!this.configLoader.current().backdeathEnabled) {
         return;
      }
      DeathPoint point = new DeathPoint(player.getWorldIdentifier(), player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch());
      this.deathPointStore.put(player.getUuid(), point);
      this.deathPointStore.saveAsync(success -> this.runOnMainThread(() -> {
         PlayerView view = this.onlineView(player);
         view.sendMessage(success ? "tpamod.back.death_saved" : "tpamod.error.save_failed");
      }));
   }

   @Override
   public boolean teleportToDeathPoint(PlayerView player) {
      if (!this.configLoader.current().backdeathEnabled) {
         player.sendMessage("tpamod.back.death_disabled");
         return false;
      }

      DeathPoint point = this.deathPointStore.get(player.getUuid());
      if (point == null) {
         player.sendMessage("tpamod.back.no_death_point");
         return false;
      }

      TeleportService service = this.teleportService.get();
      if (service == null) {
         player.sendMessage("tpamod.error.internal");
         return false;
      }

      service.teleport(player, point.world, point.x, point.y, point.z, point.yaw, point.pitch, TeleportMode.BACK_DEATH,
         (result, current) -> {
            if (result.success()) {
               PlayerView view = current != null ? current : player;
               if (!this.deathPointStore.removeIfSame(player.getUuid(), point)) {
                  // 期间写入了新的死亡点，保留它
                  view.sendMessage("tpamod.back.teleport_success");
                  return;
               }
               this.deathPointStore.saveAsync(saved -> this.runOnMainThread(() -> {
                  PlayerView target = this.onlineView(current != null ? current : player);
                  target.sendMessage(saved ? "tpamod.back.teleport_success" : "tpamod.error.save_failed");
               }));
            } else if (current != null) {
               current.sendMessage(TeleportPolicy.failureMessageKey(result.failure()));
            }
         });
      return true;
   }

   /** 传送成功后由传送服务回调，记录“传送之前在哪儿”。 */
   @Override
   public boolean recordPreTeleport(UUID playerId, String world, double x, double y, double z, float yaw, float pitch) {
      this.backPointStore.put(playerId, new BackPoint(world, x, y, z, yaw, pitch));
      return this.backPointStore.saveAsync();
   }

   @Override
   public boolean teleportToPreTeleport(PlayerView player) {
      if (!this.configLoader.current().backEnabled) {
         player.sendMessage("tpamod.back.disabled");
         return false;
      }

      BackPoint position = this.backPointStore.get(player.getUuid());
      if (position == null) {
         player.sendMessage("tpamod.back.no_pre_position");
         return false;
      }

      TeleportService service = this.teleportService.get();
      if (service == null) {
         player.sendMessage("tpamod.error.internal");
         return false;
      }

      service.teleport(player, position.world, position.x, position.y, position.z, position.yaw, position.pitch,
         TeleportMode.BACK, (result, current) -> {
            if (result.success()) {
               PlayerView view = current != null ? current : player;
               if (!this.backPointStore.removeIfSame(player.getUuid(), position)) {
                  // 已有更新的返回点，不能用旧快照覆盖
                  view.sendMessage("tpamod.back.pre_teleport_success");
                  return;
               }
               this.backPointStore.saveAsync(saved -> this.runOnMainThread(() -> {
                  PlayerView target = this.onlineView(current != null ? current : player);
                  target.sendMessage(saved ? "tpamod.back.pre_teleport_success" : "tpamod.error.save_failed");
               }));
            } else if (current != null) {
               current.sendMessage(TeleportPolicy.failureMessageKey(result.failure()));
            }
         });
      return true;
   }

   @Override
   public void clearPreTeleport(UUID playerId) {
      this.backPointStore.remove(playerId);
      this.backPointStore.saveAsync(success -> {
         if (!success) {
            LOGGER.warn("清除 {} 的 /xytpa back 快照后异步保存失败", playerId);
         }
      });
   }

   @Override
   public boolean clearDeathPoint(PlayerView player) {
      if (!this.deathPointStore.containsKey(player.getUuid())) {
         player.sendMessage("tpamod.back.no_death_record");
         return false;
      }

      this.deathPointStore.remove(player.getUuid());
      this.deathPointStore.saveAsync(success -> this.runOnMainThread(() -> {
         this.onlineView(player).sendMessage(success
            ? "tpamod.back.cleared_death_record" : "tpamod.error.save_failed");
      }));
      return true;
   }

   @Override
   public boolean saveDeathPointsAsync() {
      return this.deathPointStore.saveAsync();
   }

   @Override
   public boolean savePreTeleportsAsync() {
      return this.backPointStore.saveAsync();
   }

   @Override
   public boolean hasUnsavedData() {
      return this.deathPointStore.hasUnsavedData() || this.backPointStore.hasUnsavedData();
   }

   @Override
   public boolean retrySaveIfDirty() {
      boolean deathSaved = this.deathPointStore.retrySaveIfDirty();
      boolean preSaved = this.backPointStore.retrySaveIfDirty();
      return deathSaved && preSaved;
   }

   @Override
   public boolean saveDeathPointsNow() {
      return this.deathPointStore.saveNow();
   }

   @Override
   public boolean savePreTeleportsNow() {
      return this.backPointStore.saveNow();
   }

   private PlayerView onlineView(PlayerView fallback) {
      PlayerView online = this.onlinePlayerLookup.apply(fallback.getUuid());
      return online != null ? online : fallback;
   }

   private void runOnMainThread(Runnable task) {
      this.mainThreadExecutor.accept(task);
   }
}
