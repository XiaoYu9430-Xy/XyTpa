package tpa.teleport;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tpa.adapter.ServerPlayerAdapter;
import com.xiaoyu.xytpa.core.api.PlayerView;
import com.xiaoyu.xytpa.core.api.TeleportFailure;
import com.xiaoyu.xytpa.core.api.TeleportMode;
import com.xiaoyu.xytpa.core.config.TpaConfig;
import com.xiaoyu.xytpa.core.teleport.TeleportPolicy;

/**
 * 传送前的校验：功能开关、玩家存活、世界、禁用维度、跨世界限制、坐标安全落点。
 */
public final class TeleportValidator {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");

   private TeleportValidator() {
   }

   public record Validated(ServerPlayerAdapter player, ServerLevel targetWorld, Vec3 clampedPos, TeleportFailure failure) {
      public boolean ok() {
         return this.failure == null;
      }
   }

   public static Validated validate(PlayerView player, String worldId, double x, double y, double z,
                                    MinecraftServer server, TpaConfig config, TeleportMode mode) {
      if (!(player instanceof ServerPlayerAdapter adapter)) {
         return fail(null, TeleportFailure.PLAYER_NOT_ADAPTER);
      }

      ServerPlayer playerEntity = adapter.player;
      if (playerEntity.isRemoved() || !playerEntity.isAlive()) {
         LOGGER.warn("{} 传送失败：目标玩家已死亡或已离线", playerEntity.getName().getString());
         return fail(null, TeleportFailure.PLAYER_DEAD_OR_REMOVED);
      }

      if (!TeleportPolicy.isFeatureEnabled(config, mode)) {
         return fail(null, TeleportFailure.FEATURE_DISABLED);
      }

      ResourceLocation worldIdentifier = ResourceLocation.tryParse(worldId == null ? "" : worldId);
      if (worldIdentifier == null) {
         LOGGER.warn("{} 传送失败：世界 ID 非法 \"{}\"", playerEntity.getName().getString(), worldId);
         return fail(null, TeleportFailure.INVALID_WORLD_ID);
      }

      if (TeleportPolicy.isDimensionDisabled(config, worldIdentifier.toString())) {
         return fail(null, TeleportFailure.DIMENSION_DISABLED);
      }

      ServerLevel targetWorld = server.getLevel(ResourceKey.create(Registries.DIMENSION, worldIdentifier));
      if (targetWorld == null) {
         LOGGER.warn("{} 传送失败：世界 {} 未加载", playerEntity.getName().getString(), worldIdentifier);
         return fail(null, TeleportFailure.WORLD_NOT_LOADED);
      }

      if (!config.allowCrossWorld && playerEntity.level() != targetWorld) {
         return fail(null, TeleportFailure.CROSSWORLD_DISABLED);
      }

      if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
         LOGGER.warn("{} 传送失败：坐标非法 ({}, {}, {})", playerEntity.getName().getString(), x, y, z);
         return fail(null, TeleportFailure.INVALID_COORDINATES);
      }

      DimensionType dimensionType = targetWorld.dimensionType();
      double minY = dimensionType.minY();
      double maxY = minY + dimensionType.height() - 1.0;
      double clampedY = Math.min(Math.max(y, minY), maxY);
      WorldBorder border = targetWorld.getWorldBorder();
      Vec3 clampedPos = new Vec3(
         Mth.clamp(x, border.getMinX(), border.getMaxX() - 1.0E-5),
         clampedY,
         Mth.clamp(z, border.getMinZ(), border.getMaxZ() - 1.0E-5));
      if (clampedPos.x != x || clampedPos.z != z) {
         LOGGER.warn("{} 的传送坐标超出世界边界，已夹到 ({}, {}, {})", playerEntity.getName().getString(),
            clampedPos.x, clampedPos.y, clampedPos.z);
      }

      Vec3 safePos = SafeLocationFinder.find(targetWorld, playerEntity, clampedPos);
      if (safePos == null) {
         LOGGER.warn("{} 传送失败：目标 ({}) 附近没有安全落点", playerEntity.getName().getString(), clampedPos);
         return fail(null, TeleportFailure.UNSAFE_TARGET);
      }
      if (safePos.y != clampedPos.y) {
         LOGGER.info("{} 的传送目标 ({}) 没有直接落脚点，已调整到 ({})", playerEntity.getName().getString(), clampedPos, safePos);
      }

      return new Validated(adapter, targetWorld, safePos, null);
   }

   private static Validated fail(ServerPlayerAdapter player, TeleportFailure failure) {
      return new Validated(player, null, null, failure);
   }
}
