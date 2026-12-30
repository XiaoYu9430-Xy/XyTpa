package com.xiaoyu.xytpa.core.data.model;

public class Landmark {
   public final String name;
   public final String owner;
   public final String ownerName;
   public final String world;
   public final double x;
   public final double y;
   public final double z;
   public final float yaw;
   public final float pitch;
   public final long createdAt;

   public Landmark(String name, String owner, String ownerName, String world, double x, double y, double z, float yaw, float pitch) {
      this.name = name;
      this.owner = owner;
      this.ownerName = ownerName;
      this.world = world;
      this.x = x;
      this.y = y;
      this.z = z;
      this.yaw = yaw;
      this.pitch = pitch;
      this.createdAt = System.currentTimeMillis();
   }
}
