package com.xiaoyu.xytpa.core.data.model;

/**
 * 一次传送前的位置快照（世界 ID + 坐标 + 朝向）。
 *
 * <p>和 {@link DeathPoint} 的区别：死亡点带死亡时间、传过去之后会被清掉；
 * 这个快照是给 {@code /xytpa back} 用的“上次传送前在哪”，每次成功传送都会被覆盖，保持一条即可。</p>
 */
public class BackPoint {
   public final String world;
   public final double x;
   public final double y;
   public final double z;
   public final float yaw;
   public final float pitch;

   public BackPoint(String world, double x, double y, double z, float yaw, float pitch) {
      this.world = world;
      this.x = x;
      this.y = y;
      this.z = z;
      this.yaw = yaw;
      this.pitch = pitch;
   }
}
