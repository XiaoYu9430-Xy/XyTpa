package com.xiaoyu.xytpa.core.api;

import java.util.Map;
import java.util.UUID;

/** 传送请求相关的玩家偏好：忽略名单。 */
public interface RequestPreferenceService {
   boolean isIgnored(UUID target, UUID requester);

   void ignore(UUID target, UUID ignored, String ignoredName);

   void unignore(UUID target, UUID ignored);

   UUID findIgnoredByName(UUID target, String name);

   Map<UUID, String> getIgnoredPlayers(UUID target);

   boolean save();

   boolean saveAsync(Runnable onSuccess, Runnable onFailure);

   boolean hasUnsavedData();

   boolean retrySaveIfDirty();

   boolean saveNow();
}
