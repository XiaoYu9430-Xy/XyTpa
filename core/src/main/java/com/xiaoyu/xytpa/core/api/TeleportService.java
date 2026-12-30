package com.xiaoyu.xytpa.core.api;

import java.util.UUID;

public interface TeleportService {
   /**
     * 将玩家传送到指定世界的坐标。
     * 校验通过后可能先进入倒计时，最终结果通过回调返回；本方法不向玩家发送聊天消息。
     */
   default void teleport(PlayerView player, String worldId, double x, double y, double z, float yaw, float pitch,
                         TeleportMode mode, TeleportCallback callback) {
      this.teleport(player, worldId, x, y, z, yaw, pitch, mode, TeleportOptions.NONE, callback);
   }

   void teleport(PlayerView player, String worldId, double x, double y, double z, float yaw, float pitch,
                 TeleportMode mode, TeleportOptions options, TeleportCallback callback);

   /** 玩家退出时清理其传送冷却记录。 */
   void clearPlayerState(UUID playerId);
}
