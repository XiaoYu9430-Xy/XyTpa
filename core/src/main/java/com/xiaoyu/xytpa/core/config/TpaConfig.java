package com.xiaoyu.xytpa.core.config;

import java.util.ArrayList;
import java.util.List;

/**
 * 配置文件数据对象；字段名即 JSON 键名，属于外部契约。
 */
public class TpaConfig {
   public int maxHomesPerPlayer = 3;
   public boolean allowCrossWorld = true;
   public int maxLandmarks = 10;
   public String landmarksDataPath = "";
   public String homesDataPath = "";
   public int requestTimeoutSeconds = 60;
   public int maxPendingRequestsPerRequester = 3;
   public int maxPendingRequestsPerTarget = 5;
   public int requestCooldownSeconds = 5;
   public int teleportWarmupSeconds = 3;
   public int teleportCooldownSeconds = 5;
   public boolean blockTeleportInCombat = true;
   public boolean tpaEnabled = true;
   public boolean homeEnabled = true;
   public boolean landmarkEnabled = true;
   public boolean backEnabled = true;
   public boolean backdeathEnabled = false;
   public List<String> disabledDimensions = new ArrayList<>();
   public String chatPrefix = "[XyTpa]";
}
