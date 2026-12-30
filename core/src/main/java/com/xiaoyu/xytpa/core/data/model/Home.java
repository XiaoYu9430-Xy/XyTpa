package com.xiaoyu.xytpa.core.data.model;

import com.xiaoyu.xytpa.core.util.NameValidator;

/**
 * 一个家的位置快照。
 *
 * <p>{@code name} 是玩家输入时的原始写法（保留大小写，中文原样），只用于列表展示；
 * 查表用的键是规范化后的小写名（见 {@link NameValidator}）。旧版本的数据文件里没有这个字段，
 * 读出来是 null，展示时回退到键名即可。</p>
 */
public class Home {
   public final String name;
   public final String world;
   public final double x;
   public final double y;
   public final double z;
   public final float yaw;
   public final float pitch;
   public final long createdAt;

   public Home(String name, String world, double x, double y, double z, float yaw, float pitch) {
      this.name = name;
      this.world = world;
      this.x = x;
      this.y = y;
      this.z = z;
      this.yaw = yaw;
      this.pitch = pitch;
      this.createdAt = System.currentTimeMillis();
   }
}
