package com.xiaoyu.xytpa.core.api;

import java.util.UUID;

public interface BackService {
   void recordDeathPoint(PlayerView player);

   boolean teleportToDeathPoint(PlayerView player);

   /** 传送成功后记录“传送之前在哪儿”；返回是否成功提交保存。 */
   boolean recordPreTeleport(UUID playerId, String world, double x, double y, double z, float yaw, float pitch);

   /** 回到上一次传送前的位置；成功后清除该返回点，不能反复使用。 */
   boolean teleportToPreTeleport(PlayerView player);

   /** 玩家死亡后清掉上一次传送前的快照，避免 /xytpa back 绕过死亡惩罚。 */
   void clearPreTeleport(UUID playerId);

   boolean clearDeathPoint(PlayerView player);

   boolean saveDeathPointsAsync();

   boolean savePreTeleportsAsync();

   boolean hasUnsavedData();

   boolean retrySaveIfDirty();

   boolean saveDeathPointsNow();

   boolean savePreTeleportsNow();
}
