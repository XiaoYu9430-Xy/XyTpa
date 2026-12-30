package com.xiaoyu.xytpa.core.data;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.xiaoyu.xytpa.core.data.model.DeathPoint;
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

public class DeathPointStore {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");
   private final Map<UUID, DeathPoint> deathPoints = new ConcurrentHashMap<>();
   private final Gson gson = new Gson();
   private final SaveTracker saveTracker = new SaveTracker();
   private Path deathPath;
   private volatile boolean writeBlocked;
   private volatile LoadFailure loadFailure = LoadFailure.NONE;

   public DeathPointStore(Path deathPath) {
      this.deathPath = deathPath;
   }

   /** 启动时切到当前存档的数据文件并重新读盘。 */
   public boolean relocate(Path deathPath) {
      Path target = deathPath.toAbsolutePath().normalize();
      boolean changed = !target.equals(this.deathPath);
      this.deathPath = target;
      if (changed) {
         // 切换存档时先清空旧数据，读取失败也不能沿用上一世界的内存
         this.deathPoints.clear();
         this.saveTracker.reset();
      }
      return this.load();
   }

   /** 最近一次加载失败的原因；加载成功为 NONE。 */
   public LoadFailure loadFailure() {
      return this.loadFailure;
   }

   public DeathPoint get(UUID playerId) {
      return this.deathPoints.get(playerId);
   }

   public void put(UUID playerId, DeathPoint point) {
      this.deathPoints.put(playerId, point);
   }

   public void remove(UUID playerId) {
      this.deathPoints.remove(playerId);
   }

   /** 仅移除仍指向同一对象的死亡点。 */
   public boolean removeIfSame(UUID playerId, DeathPoint point) {
      return this.deathPoints.remove(playerId, point);
   }

   public boolean containsKey(UUID playerId) {
      return this.deathPoints.containsKey(playerId);
   }

   /** 异步保存；写入在后台线程执行。 */
   public boolean saveAsync() {
      return this.saveAsync(null);
   }

   public boolean saveAsync(SaveCallback callback) {
      if (this.writeBlocked) {
         this.saveTracker.markDirty();
         LOGGER.warn("死亡点当前不可写，跳过异步保存: {}", this.deathPath);
         notifyCallback(callback, false);
         return false;
      }

      String json;
      try {
         json = this.gson.toJson(this.deathPoints);
      } catch (Exception e) {
         this.saveTracker.markDirty();
         LOGGER.error("序列化死亡点失败", e);
         notifyCallback(callback, false);
         return false;
      }

      Path target = this.deathPath;
      SaveTracker.SaveAttempt attempt = this.saveTracker.begin();
      boolean submitted = AsyncSaver.submit("死亡点", () -> {
         boolean written = false;
         try {
            written = JsonStorage.writeAtomic(target, json);
            if (!written) {
               LOGGER.error("异步保存死亡点失败，保留原文件并等待后续重试: {}", target);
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
         LOGGER.error("死亡点保存回调执行失败", e);
      }
   }

   /** 同步保存，用于关服。 */
   public boolean saveNow() {
      if (this.writeBlocked) {
         this.saveTracker.markDirty();
         LOGGER.warn("死亡点当前不可写，跳过同步保存: {}", this.deathPath);
         return false;
      }

      SaveTracker.SaveAttempt attempt = null;
      try {
         String json = this.gson.toJson(this.deathPoints);
         Path target = this.deathPath;
         attempt = this.saveTracker.begin();
         SaveTracker.SaveAttempt activeAttempt = attempt;
         boolean saved = AsyncSaver.submitAndWait("死亡点", () -> {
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
            LOGGER.error("同步保存死亡点失败或超时: {}", target);
         }
         return saved;
      } catch (Exception e) {
         if (attempt != null) {
            attempt.failure();
         } else {
            this.saveTracker.markDirty();
         }
         LOGGER.error("保存死亡点失败", e);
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
         json = JsonStorage.readString(this.deathPath);
      } catch (IOException e) {
         this.writeBlocked = true;
         this.loadFailure = LoadFailure.READ_FAILED;
         LOGGER.error("读取死亡点 {} 失败，保留原文件并暂停写入", this.deathPath, e);
         return false;
      }

      if (json == null) {
         if (!this.deathPoints.isEmpty()) {
            this.writeBlocked = true;
            this.loadFailure = LoadFailure.MISSING_WITH_DATA;
            LOGGER.error("死亡点 {} 不存在，保留内存数据并暂停写入", this.deathPath);
            return false;
         }
         this.writeBlocked = false;
         this.loadFailure = LoadFailure.NONE;
         this.deathPoints.clear();
         this.saveTracker.reset();
         return true;
      }

      if (json.isBlank()) {
         return this.handleCorrupt("为空", null);
      }

      try {
         Map<UUID, DeathPoint> loaded = this.gson.fromJson(json, (new TypeToken<Map<UUID, DeathPoint>>() {}).getType());
         if (loaded == null) {
            return this.handleCorrupt("不是预期的 JSON 对象", null);
         }
         if (hasNullEntry(loaded)) {
            return this.handleCorrupt("包含空值", null);
         }

         this.deathPoints.clear();
         this.deathPoints.putAll(loaded);
         this.writeBlocked = false;
         this.loadFailure = LoadFailure.NONE;
         this.saveTracker.reset();
         return true;
      } catch (Exception e) {
         return this.handleCorrupt("解析失败", e);
      }
   }

   private static boolean hasNullEntry(Map<UUID, DeathPoint> map) {
      for (Map.Entry<UUID, DeathPoint> entry : map.entrySet()) {
         if (entry.getKey() == null || entry.getValue() == null) {
            return true;
         }
      }
      return false;
   }

   private boolean handleCorrupt(String problem, Exception error) {
      boolean backupFailed = JsonStorage.backupCorrupt(this.deathPath) == null;
      this.writeBlocked = backupFailed;
      this.loadFailure = backupFailed ? LoadFailure.CORRUPT_BACKUP_FAILED : LoadFailure.CORRUPT_BACKED_UP;
      String outcome = backupFailed ? "备份失败，暂停写入" : "已备份，按空数据启动";
      if (error == null) {
         LOGGER.error("死亡点 {} {}，{}", this.deathPath, problem, outcome);
      } else {
         LOGGER.error("死亡点 {} {}，{}", this.deathPath, problem, outcome, error);
      }
      this.deathPoints.clear();
      this.saveTracker.reset();
      return false;
   }
}
