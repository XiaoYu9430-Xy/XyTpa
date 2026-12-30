package tpa.teleport;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tpa.adapter.ServerPlayerAdapter;
import com.xiaoyu.xytpa.core.api.BackService;
import com.xiaoyu.xytpa.core.api.PlayerView;
import com.xiaoyu.xytpa.core.api.TeleportCallback;
import com.xiaoyu.xytpa.core.api.TeleportFailure;
import com.xiaoyu.xytpa.core.api.TeleportMode;
import com.xiaoyu.xytpa.core.api.TeleportOptions;
import com.xiaoyu.xytpa.core.api.TeleportResult;
import com.xiaoyu.xytpa.core.api.TeleportService;
import tpa.chat.Messages;
import com.xiaoyu.xytpa.core.config.ConfigLoader;
import com.xiaoyu.xytpa.core.config.TpaConfig;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 传送服务：校验、倒计时、玩家间传送冷却与安全传送；成功后统一记录 /xytpa back 快照。
 */
public class TeleportServiceImpl implements TeleportService {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");

   private final MinecraftServer server;
   private final BackService backService;
   private final ConfigLoader configLoader;
   private final TeleportCountdownService countdownService;
   private final Map<UUID, Long> cooldownUntil = new HashMap<>();
   private final Map<UUID, Reservation> cooldownReservations = new HashMap<>();
   private long nextReservationId;

   public TeleportServiceImpl(MinecraftServer server, BackService backService, ConfigLoader configLoader,
                              TeleportCountdownService countdownService) {
      this.server = server;
      this.backService = backService;
      this.configLoader = configLoader;
      this.countdownService = countdownService;
   }

   @Override
   public void teleport(PlayerView player, String worldId, double x, double y, double z, float yaw, float pitch,
                        TeleportMode mode, TeleportOptions options, TeleportCallback callback) {
      TeleportOptions teleportOptions = options == null ? TeleportOptions.NONE : options;
      TpaConfig config = this.configLoader.current();
      TeleportValidator.Validated validated = TeleportValidator.validate(player, worldId, x, y, z, this.server, config, mode);
      if (!validated.ok()) {
         callback.onResult(TeleportResult.fail(validated.failure()), player);
         return;
      }

      ServerPlayer playerEntity = validated.player().player;
      UUID playerId = playerEntity.getUUID();
      UUID cooldownOwnerId = cooldownOwner(mode, teleportOptions, playerId);
      if (this.countdownService.isPending(playerId)) {
         callback.onResult(TeleportResult.fail(TeleportFailure.ALREADY_TELEPORTING), validated.player());
         return;
      }
      if (config.blockTeleportInCombat && isInCombat(playerEntity, this.server)) {
         callback.onResult(TeleportResult.fail(TeleportFailure.IN_COMBAT), validated.player());
         return;
      }
      if (isPlayerToPlayer(mode) && cooldownOwnerId != null && this.isOnCooldown(cooldownOwnerId)) {
         callback.onResult(TeleportResult.fail(TeleportFailure.TELEPORT_COOLDOWN,
            this.remainingCooldownSeconds(cooldownOwnerId)), validated.player());
         return;
      }

      if (config.teleportWarmupSeconds <= 0) {
         TeleportResult result = this.execute(validated, mode, yaw, pitch, cooldownOwnerId);
         callback.onResult(result, validated.player());
         return;
      }

      Reservation reservation = this.reserveCooldown(cooldownOwnerId, config.teleportWarmupSeconds,
         config.teleportCooldownSeconds);
      try {
         this.countdownService.start(playerEntity, config.teleportWarmupSeconds,
            () -> this.finishAndNotify(playerId, worldId, x, y, z, yaw, pitch, mode, teleportOptions,
               cooldownOwnerId, reservation, callback),
            () -> this.releaseReservation(cooldownOwnerId, reservation));
      } catch (RuntimeException e) {
         this.releaseReservation(cooldownOwnerId, reservation);
         LOGGER.error("启动传送倒计时失败", e);
         callback.onResult(TeleportResult.fail(TeleportFailure.TELEPORT_EXCEPTION), validated.player());
      }
   }

   /**
    * 倒计时结束后重新解析当前在线玩家；TPA 类传送还会重新读取另一名玩家的最新位置。
    * 玩家在倒计时期间重进时使用新的实体；离线时返回失败并释放倒计时锁。
    */
   private void finishAndNotify(UUID moverId, String worldId, double x, double y, double z, float yaw, float pitch,
                                 TeleportMode mode, TeleportOptions options, UUID cooldownOwnerId,
                                 Reservation reservation, TeleportCallback callback) {
      FinishOutcome outcome;
      try {
         try {
            outcome = this.finishTeleport(moverId, worldId, x, y, z, yaw, pitch, mode, options, cooldownOwnerId);
         } catch (RuntimeException e) {
            LOGGER.error("完成传送时出现异常", e);
            ServerPlayer current = this.server.getPlayerList().getPlayer(moverId);
            outcome = new FinishOutcome(TeleportResult.fail(TeleportFailure.TELEPORT_EXCEPTION),
               current == null ? null : new ServerPlayerAdapter(current));
         }
      } finally {
         this.releaseReservation(cooldownOwnerId, reservation);
      }
      try {
         callback.onResult(outcome.result(), outcome.view());
      } catch (Exception e) {
         LOGGER.error("发送传送结果回调失败", e);
      }
   }

   private FinishOutcome finishTeleport(UUID moverId, String worldId, double x, double y, double z, float yaw,
                                        float pitch, TeleportMode mode, TeleportOptions options,
                                        UUID cooldownOwnerId) {
      ServerPlayer currentPlayer = this.server.getPlayerList().getPlayer(moverId);
      if (currentPlayer == null) {
         return new FinishOutcome(TeleportResult.fail(TeleportFailure.PLAYER_DEAD_OR_REMOVED), null);
      }

      ServerPlayerAdapter currentView = new ServerPlayerAdapter(currentPlayer);
      String targetWorldId = worldId;
      double targetX = x;
      double targetY = y;
      double targetZ = z;
      float targetYaw = yaw;
      float targetPitch = pitch;
      if (options.liveAnchorId() != null) {
         ServerPlayer anchor = this.server.getPlayerList().getPlayer(options.liveAnchorId());
         if (anchor == null || anchor.isRemoved() || !anchor.isAlive()) {
            return new FinishOutcome(TeleportResult.fail(TeleportFailure.PLAYER_DEAD_OR_REMOVED), currentView);
         }
         targetWorldId = anchor.level().dimension().identifier().toString();
         targetX = anchor.getX();
         targetY = anchor.getY();
         targetZ = anchor.getZ();
         targetYaw = anchor.getYRot();
         targetPitch = anchor.getXRot();
      }

      TpaConfig config = this.configLoader.current();
      TeleportValidator.Validated validated = TeleportValidator.validate(currentView, targetWorldId, targetX, targetY,
         targetZ, this.server, config, mode);
      if (!validated.ok()) {
         return new FinishOutcome(TeleportResult.fail(validated.failure()), currentView);
      }
      if (config.blockTeleportInCombat && isInCombat(validated.player().player, this.server)) {
         return new FinishOutcome(TeleportResult.fail(TeleportFailure.IN_COMBAT), validated.player());
      }

      if (isPlayerToPlayer(mode) && cooldownOwnerId != null && this.isCommittedCooldown(cooldownOwnerId)) {
         return new FinishOutcome(TeleportResult.fail(TeleportFailure.TELEPORT_COOLDOWN,
            this.remainingCommittedCooldownSeconds(cooldownOwnerId)), validated.player());
      }
      TeleportResult result = this.execute(validated, mode, targetYaw, targetPitch, cooldownOwnerId);
      return new FinishOutcome(result, validated.player());
   }

   private static boolean isInCombat(ServerPlayer player, MinecraftServer server) {
      if (player.hurtTime > 0) {
         return true;
      }
      if (player.getLastHurtByMob() == null) {
         return false;
      }
      return server.getTickCount() - player.getLastHurtByMobTimestamp() < 100;
   }

   private static UUID cooldownOwner(TeleportMode mode, TeleportOptions options, UUID moverId) {
      if (!isPlayerToPlayer(mode)) {
         return null;
      }
      return options.cooldownOwnerId() != null ? options.cooldownOwnerId() : moverId;
   }

   private TeleportResult execute(TeleportValidator.Validated validated, TeleportMode mode, float yaw, float pitch,
                                  UUID cooldownOwnerId) {
      ServerPlayer playerEntity = validated.player().player;
      ServerLevel targetWorld = validated.targetWorld();
      Vec3 targetPos = validated.clampedPos();
      UUID playerId = playerEntity.getUUID();

      String fromWorld = playerEntity.level().dimension().identifier().toString();
      Vec3 fromPos = playerEntity.position();
      float fromYaw = playerEntity.getYRot();
      float fromPitch = playerEntity.getXRot();

      boolean teleported;
      try {
         teleported = playerEntity.teleportTo(targetWorld, targetPos.x, targetPos.y, targetPos.z, java.util.Set.of(), yaw, pitch, true);
      } catch (Exception e) {
         LOGGER.error("{} 传送时抛出异常", playerEntity.getName().getString(), e);
         return TeleportResult.fail(TeleportFailure.TELEPORT_EXCEPTION);
      }

      if (!teleported || playerEntity.level() != targetWorld) {
         LOGGER.warn("{} 传送后仍在世界 {}，目标世界 {}", playerEntity.getName().getString(),
            playerEntity.level().dimension().identifier(), targetWorld.dimension().identifier());
         return TeleportResult.fail(TeleportFailure.WORLD_MISMATCH);
      }

      // /xytpa back 与 /xytpa backdeath 不覆盖“传送前位置”；死亡时由死亡监听清空旧快照。
      if (this.backService != null && mode != TeleportMode.BACK && mode != TeleportMode.BACK_DEATH) {
         boolean saved = this.backService.recordPreTeleport(playerId, fromWorld, fromPos.x, fromPos.y, fromPos.z, fromYaw, fromPitch);
         if (!saved) {
            Messages.sendKey(playerEntity, "tpamod.error.save_failed");
         }
      }

      if (isPlayerToPlayer(mode)) {
         UUID cooldownSubject = cooldownOwnerId != null ? cooldownOwnerId : playerId;
         long cooldownTicks = (long)this.configLoader.current().teleportCooldownSeconds * 20L;
         if (cooldownTicks > 0) {
            this.cooldownUntil.put(cooldownSubject, (long)this.server.getTickCount() + cooldownTicks);
         } else {
            this.cooldownUntil.remove(cooldownSubject);
         }
      }
      return TeleportResult.ok();
   }

   private static boolean isPlayerToPlayer(TeleportMode mode) {
      return mode == TeleportMode.TPA || mode == TeleportMode.TPA_HERE;
   }

   /** 玩家退出时只清理已过期的传送冷却记录；未过期的保留，避免退服重进绕过冷却。 */
   @Override
   public void clearPlayerState(UUID playerId) {
      if (playerId == null) {
         return;
      }
      long nowTicks = this.server.getTickCount();
      this.cooldownUntil.computeIfPresent(playerId,
         (id, until) -> until <= nowTicks ? null : until);
      this.cooldownReservations.computeIfPresent(playerId,
         (id, reservation) -> reservation.expiresAt <= nowTicks ? null : reservation);
   }

   private boolean isOnCooldown(UUID playerId) {
      return this.isCommittedCooldown(playerId) || this.isReserved(playerId);
   }

   private boolean isCommittedCooldown(UUID playerId) {
      Long until = this.cooldownUntil.get(playerId);
      if (until == null) {
         return false;
      }
      if (until <= this.server.getTickCount()) {
         this.cooldownUntil.remove(playerId);
         return false;
      }
      return true;
   }

   private int remainingCommittedCooldownSeconds(UUID playerId) {
      Long until = this.cooldownUntil.get(playerId);
      if (until == null) {
         return 0;
      }
      long remainingTicks = until - this.server.getTickCount();
      if (remainingTicks <= 0) {
         this.cooldownUntil.remove(playerId);
         return 0;
      }
      return (int)Math.max(1L, (remainingTicks + 19L) / 20L);
   }

   private int remainingCooldownSeconds(UUID playerId) {
      int committed = this.remainingCommittedCooldownSeconds(playerId);
      int reserved = 0;
      Reservation reservation = this.cooldownReservations.get(playerId);
      if (reservation != null) {
         long remainingTicks = reservation.expiresAt - this.server.getTickCount();
         if (remainingTicks <= 0) {
            this.cooldownReservations.remove(playerId);
         } else {
            reserved = (int)Math.max(1L, (remainingTicks + 19L) / 20L);
         }
      }
      return Math.max(committed, reserved);
   }

   private boolean isReserved(UUID playerId) {
      Reservation reservation = this.cooldownReservations.get(playerId);
      if (reservation == null) {
         return false;
      }
      if (reservation.expiresAt <= this.server.getTickCount()) {
         this.cooldownReservations.remove(playerId);
         return false;
      }
      return true;
   }

   private Reservation reserveCooldown(UUID cooldownOwnerId, int warmupSeconds, int cooldownSeconds) {
      if (cooldownOwnerId == null || cooldownSeconds <= 0) {
         return null;
      }
      long expiresAt = (long)this.server.getTickCount()
         + (long)warmupSeconds * 20L + (long)cooldownSeconds * 20L;
      Reservation reservation = new Reservation(++this.nextReservationId, expiresAt);
      this.cooldownReservations.put(cooldownOwnerId, reservation);
      return reservation;
   }

   private void releaseReservation(UUID cooldownOwnerId, Reservation reservation) {
      if (cooldownOwnerId == null || reservation == null) {
         return;
      }
      Reservation current = this.cooldownReservations.get(cooldownOwnerId);
      if (current != null && current.id == reservation.id) {
         this.cooldownReservations.remove(cooldownOwnerId);
      }
   }

   private record Reservation(long id, long expiresAt) {
   }

   private record FinishOutcome(TeleportResult result, PlayerView view) {
   }
}
