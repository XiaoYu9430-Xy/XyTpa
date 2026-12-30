package com.xiaoyu.xytpa.core.data;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.xiaoyu.xytpa.core.data.model.PlayerRequestPreferences;
import com.xiaoyu.xytpa.core.data.storage.AsyncSaver;
import com.xiaoyu.xytpa.core.data.storage.JsonStorage;
import com.xiaoyu.xytpa.core.data.storage.LoadFailure;
import com.xiaoyu.xytpa.core.data.storage.SaveCallback;
import com.xiaoyu.xytpa.core.data.storage.SaveTracker;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 请求偏好存储：主线程序列化，后台线程写入。 */
public class RequestPreferenceStore {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");
   private final Map<UUID, PlayerRequestPreferences> preferences = new ConcurrentHashMap<>();
   private final Gson gson = new Gson();
   private final SaveTracker saveTracker = new SaveTracker();
   private Path path;
   private volatile boolean writeBlocked;
   private volatile LoadFailure loadFailure = LoadFailure.NONE;

   public RequestPreferenceStore(Path path) {
      this.path = path;
   }

   public boolean relocate(Path path) {
      Path target = path.toAbsolutePath().normalize();
      boolean changed = !target.equals(this.path);
      this.path = target;
      if (changed) {
         // 切换存档时先清空旧数据，读取失败也不能沿用上一世界的内存
         this.preferences.clear();
         this.saveTracker.reset();
      }
      return this.load();
   }

   /** 最近一次加载失败的原因；加载成功为 NONE。 */
   public LoadFailure loadFailure() {
      return this.loadFailure;
   }

   public PlayerRequestPreferences get(UUID playerId) {
      return this.preferences.get(playerId);
   }

   public PlayerRequestPreferences getOrCreate(UUID playerId) {
      return this.preferences.computeIfAbsent(playerId, k -> new PlayerRequestPreferences());
   }

   public boolean saveAsync() {
      return this.saveAsync(null);
   }

   public boolean saveAsync(SaveCallback callback) {
      if (this.writeBlocked) {
         this.saveTracker.markDirty();
         LOGGER.warn("请求偏好当前不可写，跳过异步保存: {}", this.path);
         notifyCallback(callback, false);
         return false;
      }

      String json;
      try {
         json = this.gson.toJson(this.preferences);
      } catch (Exception e) {
         this.saveTracker.markDirty();
         LOGGER.error("序列化请求偏好失败", e);
         notifyCallback(callback, false);
         return false;
      }

      Path target = this.path;
      SaveTracker.SaveAttempt attempt = this.saveTracker.begin();
      boolean submitted = AsyncSaver.submit("请求偏好", () -> {
         boolean written = false;
         try {
            written = JsonStorage.writeAtomic(target, json);
            if (!written) {
               LOGGER.error("异步保存请求偏好失败，保留原文件并等待后续重试: {}", target);
            }
         } finally {
            if (written) {
               attempt.success();
            } else {
               attempt.failure();
            }
            notifyCallback(callback, written);
         }
      });
      if (!submitted) {
         attempt.failure();
         notifyCallback(callback, false);
      }
      return submitted;
   }

   private static void notifyCallback(SaveCallback callback, boolean success) {
      if (callback == null) {
         return;
      }
      try {
         callback.onComplete(success);
      } catch (Exception e) {
         LOGGER.error("请求偏好保存回调执行失败", e);
      }
   }

   public boolean saveNow() {
      if (this.writeBlocked) {
         this.saveTracker.markDirty();
         LOGGER.warn("请求偏好当前不可写，跳过同步保存: {}", this.path);
         return false;
      }

      SaveTracker.SaveAttempt attempt = null;
      try {
         String json = this.gson.toJson(this.preferences);
         Path target = this.path;
         attempt = this.saveTracker.begin();
         SaveTracker.SaveAttempt activeAttempt = attempt;
         boolean saved = AsyncSaver.submitAndWait("请求偏好", () -> {
            boolean written = false;
            try {
               written = JsonStorage.writeAtomic(target, json);
            } finally {
               if (written) {
                  activeAttempt.success();
               } else {
                  activeAttempt.failure();
               }
            }
            return written;
         }, 5000L);
         if (!saved) {
            attempt.failure();
            LOGGER.error("同步保存请求偏好失败或超时: {}", target);
         }
         return saved;
      } catch (Exception e) {
         if (attempt != null) {
            attempt.failure();
         } else {
            this.saveTracker.markDirty();
         }
         LOGGER.error("保存请求偏好失败", e);
         return false;
      }
   }

   public boolean hasUnsavedData() {
      return this.saveTracker.isDirty();
   }

   public boolean retrySaveIfDirty() {
      if (!this.saveTracker.isDirty() || this.saveTracker.hasPending()) {
         return true;
      }
      if (this.writeBlocked) {
         return false;
      }
      return this.saveAsync();
   }

   public boolean load() {
      String json;
      try {
         json = JsonStorage.readString(this.path);
      } catch (IOException e) {
         this.writeBlocked = true;
         this.loadFailure = LoadFailure.READ_FAILED;
         LOGGER.error("读取请求偏好 {} 失败，保留原文件并暂停写入", this.path, e);
         return false;
      }

      if (json == null) {
         if (!this.preferences.isEmpty()) {
            this.writeBlocked = true;
            this.loadFailure = LoadFailure.MISSING_WITH_DATA;
            LOGGER.error("请求偏好 {} 不存在，保留内存数据并暂停写入", this.path);
            return false;
         }
         this.writeBlocked = false;
         this.loadFailure = LoadFailure.NONE;
         this.preferences.clear();
         this.saveTracker.reset();
         return true;
      }

      if (json.isBlank()) {
         return this.handleCorrupt("为空", null);
      }

      try {
         Map<UUID, PlayerRequestPreferences> loaded = this.gson.fromJson(json,
            (new TypeToken<Map<UUID, PlayerRequestPreferences>>() {}).getType());
         if (loaded == null) {
            return this.handleCorrupt("不是预期的 JSON 对象", null);
         }

         this.preferences.clear();
         for (Map.Entry<UUID, PlayerRequestPreferences> entry : loaded.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
               continue;
            }
            PlayerRequestPreferences value = entry.getValue();
            value.ignoredPlayers = value.ignoredPlayers == null
               ? new ConcurrentHashMap<>() : new ConcurrentHashMap<>(value.ignoredPlayers);
            this.preferences.put(entry.getKey(), value);
         }
         this.writeBlocked = false;
         this.loadFailure = LoadFailure.NONE;
         this.saveTracker.reset();
         return true;
      } catch (Exception e) {
         return this.handleCorrupt("解析失败", e);
      }
   }

   private boolean handleCorrupt(String problem, Exception error) {
      boolean backupFailed = JsonStorage.backupCorrupt(this.path) == null;
      this.writeBlocked = backupFailed;
      this.loadFailure = backupFailed ? LoadFailure.CORRUPT_BACKUP_FAILED : LoadFailure.CORRUPT_BACKED_UP;
      String outcome = backupFailed ? "备份失败，暂停写入" : "已备份，按空数据启动";
      if (error == null) {
         LOGGER.error("请求偏好 {} {}，{}", this.path, problem, outcome);
      } else {
         LOGGER.error("请求偏好 {} {}，{}", this.path, problem, outcome, error);
      }
      this.preferences.clear();
      this.saveTracker.reset();
      return false;
   }
}
