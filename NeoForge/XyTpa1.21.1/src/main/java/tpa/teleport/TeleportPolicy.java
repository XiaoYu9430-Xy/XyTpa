package tpa.teleport;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import tpa.api.TeleportFailure;
import tpa.api.TeleportMode;
import tpa.config.TpaConfig;

import java.util.Locale;

/** 传送策略：功能开关、禁用维度、战斗判断与失败原因对应的本地化键。 */
public final class TeleportPolicy {
   private TeleportPolicy() {
   }

   public static boolean isFeatureEnabled(TpaConfig config, TeleportMode mode) {
      return switch (mode) {
         case HOME -> config.homeEnabled;
         case LANDMARK -> config.landmarkEnabled;
         case TPA, TPA_HERE -> config.tpaEnabled;
         case BACK -> config.backEnabled;
         case BACK_DEATH -> config.backdeathEnabled;
      };
   }

   public static boolean isDimensionDisabled(TpaConfig config, String worldId) {
      if (config.disabledDimensions == null || worldId == null) {
         return false;
      }
      String normalized = worldId.toLowerCase(Locale.ROOT);
      for (String dimension : config.disabledDimensions) {
         if (dimension != null && dimension.equalsIgnoreCase(normalized)) {
            return true;
         }
      }
      return false;
   }

   public static boolean isInCombat(ServerPlayer player, MinecraftServer server) {
      if (player.hurtTime > 0) {
         return true;
      }
      if (player.getLastHurtByMob() == null) {
         return false;
      }
      return server.getTickCount() - player.getLastHurtByMobTimestamp() < 100;
   }

   public static String failureMessageKey(TeleportFailure failure) {
      if (failure == null) {
         return "tpamod.teleport.failure.generic";
      }
      return switch (failure) {
         case FEATURE_DISABLED -> "tpamod.teleport.failure.feature_disabled";
         case DIMENSION_DISABLED -> "tpamod.teleport.failure.dimension_disabled";
         case CROSSWORLD_DISABLED -> "tpamod.teleport.failure.crossworld_disabled";
         case UNSAFE_TARGET -> "tpamod.teleport.failure.unsafe_target";
         case TELEPORT_COOLDOWN -> "tpamod.teleport.failure.cooldown";
         case IN_COMBAT -> "tpamod.teleport.failure.in_combat";
         case ALREADY_TELEPORTING -> "tpamod.teleport.failure.already_teleporting";
         case PLAYER_DEAD_OR_REMOVED -> "tpamod.teleport.failure.player_offline";
         case INVALID_WORLD_ID, WORLD_NOT_LOADED, INVALID_COORDINATES -> "tpamod.teleport.failure.invalid_target";
         default -> "tpamod.teleport.failure.generic";
      };
   }
}
