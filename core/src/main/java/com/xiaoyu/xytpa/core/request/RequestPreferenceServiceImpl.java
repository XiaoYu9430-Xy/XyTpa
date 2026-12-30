package com.xiaoyu.xytpa.core.request;

import com.xiaoyu.xytpa.core.api.RequestPreferenceService;
import com.xiaoyu.xytpa.core.data.RequestPreferenceStore;
import com.xiaoyu.xytpa.core.data.model.PlayerRequestPreferences;
import com.xiaoyu.xytpa.core.data.storage.LoadFailure;
import com.xiaoyu.xytpa.core.data.storage.SaveCallback;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 请求偏好业务层。 */
public class RequestPreferenceServiceImpl implements RequestPreferenceService {
   private final RequestPreferenceStore store;

   public RequestPreferenceServiceImpl(RequestPreferenceStore store) {
      this.store = store;
   }

   public boolean relocate(Path path) {
      return this.store.relocate(path);
   }

   public LoadFailure loadFailure() {
      return this.store.loadFailure();
   }

   @Override
   public boolean isIgnored(UUID target, UUID requester) {
      PlayerRequestPreferences preferences = this.store.get(target);
      return preferences != null && preferences.ignoredPlayers.containsKey(requester);
   }

   @Override
   public void ignore(UUID target, UUID ignored, String ignoredName) {
      this.store.getOrCreate(target).ignoredPlayers.put(ignored, ignoredName);
   }

   @Override
   public void unignore(UUID target, UUID ignored) {
      PlayerRequestPreferences preferences = this.store.get(target);
      if (preferences != null) {
         preferences.ignoredPlayers.remove(ignored);
      }
   }

   @Override
   public UUID findIgnoredByName(UUID target, String name) {
      PlayerRequestPreferences preferences = this.store.get(target);
      if (preferences == null || name == null) {
         return null;
      }
      String trimmed = name.trim();
      for (Map.Entry<UUID, String> entry : preferences.ignoredPlayers.entrySet()) {
         if (entry.getValue() != null && entry.getValue().equalsIgnoreCase(trimmed)) {
            return entry.getKey();
         }
      }
      return null;
   }

   @Override
   public Map<UUID, String> getIgnoredPlayers(UUID target) {
      PlayerRequestPreferences preferences = this.store.get(target);
      if (preferences == null) {
         return Map.of();
      }
      return new LinkedHashMap<>(preferences.ignoredPlayers);
   }

   @Override
   public boolean save() {
      return this.store.saveAsync();
   }

   @Override
   public boolean saveAsync(Runnable onSuccess, Runnable onFailure) {
      return this.store.saveAsync(new SaveCallback() {
         @Override
         public void onComplete(boolean success) {
            if (success) {
               if (onSuccess != null) {
                  onSuccess.run();
               }
            } else if (onFailure != null) {
               onFailure.run();
            }
         }
      });
   }

   @Override
   public boolean hasUnsavedData() {
      return this.store.hasUnsavedData();
   }

   @Override
   public boolean retrySaveIfDirty() {
      return this.store.retrySaveIfDirty();
   }

   @Override
   public boolean saveNow() {
      return this.store.saveNow();
   }
}
