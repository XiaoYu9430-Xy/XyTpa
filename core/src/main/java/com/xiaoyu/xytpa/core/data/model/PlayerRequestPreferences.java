package com.xiaoyu.xytpa.core.data.model;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 单个玩家对传送请求的偏好；缺省表示没有忽略任何人。 */
public class PlayerRequestPreferences {
   public Map<UUID, String> ignoredPlayers = new ConcurrentHashMap<>();
}
