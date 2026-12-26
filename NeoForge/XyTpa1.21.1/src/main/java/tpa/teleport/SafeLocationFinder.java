package tpa.teleport;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 在目标位置附近寻找可站立的位置：支撑块上方、玩家碰撞箱无阻挡、脚下不是岩浆。
 * 先尝试原坐标，再尝试上方 3 格，最后向下找最多 16 格。
 */
public final class SafeLocationFinder {
   private static final int SEARCH_UP = 3;
   private static final int SEARCH_DOWN = 16;

   private SafeLocationFinder() {
   }

   public static Vec3 find(ServerLevel world, ServerPlayer player, Vec3 preferred) {
      DimensionType dimension = world.dimensionType();
      double minY = dimension.minY();
      double maxY = minY + dimension.height() - 1.0;

      if (isSafe(world, player, preferred)) {
         return preferred;
      }

      for (int offset = 1; offset <= SEARCH_UP; offset++) {
         Vec3 candidate = new Vec3(preferred.x, preferred.y + offset, preferred.z);
         if (candidate.y <= maxY && isSafe(world, player, candidate)) {
            return candidate;
         }
      }

      for (int offset = 1; offset <= SEARCH_DOWN; offset++) {
         double y = preferred.y - offset;
         if (y < minY) {
            break;
         }
         Vec3 candidate = new Vec3(preferred.x, y, preferred.z);
         if (isSafe(world, player, candidate)) {
            return candidate;
         }
      }

      return null;
   }

   private static boolean isSafe(ServerLevel world, ServerPlayer player, Vec3 position) {
      BlockPos feetPos = BlockPos.containing(position.x, position.y, position.z);
      BlockState feetState = world.getBlockState(feetPos);
      if (feetState.getFluidState().is(FluidTags.LAVA)) {
         return false;
      }

      BlockPos belowPos = feetPos.below();
      if (belowPos.getY() < world.getMinBuildHeight()) {
         return false;
      }
      BlockState belowState = world.getBlockState(belowPos);
      if (belowState.getFluidState().is(FluidTags.LAVA)) {
         return false;
      }
      if (belowState.getCollisionShape(world, belowPos).isEmpty()) {
         return false;
      }

      double width = player.getBbWidth();
      double height = player.getBbHeight();
      AABB box = new AABB(position.x - width / 2.0, position.y, position.z - width / 2.0,
         position.x + width / 2.0, position.y + height, position.z + width / 2.0);
      if (!world.noCollision(player, box)) {
         return false;
      }

      // 头部所在方块也不能是岩浆
      BlockPos headPos = BlockPos.containing(position.x, position.y + height - 0.01, position.z);
      return !world.getBlockState(headPos).getFluidState().is(FluidTags.LAVA);
   }
}
