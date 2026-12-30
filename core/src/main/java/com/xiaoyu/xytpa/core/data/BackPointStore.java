package com.xiaoyu.xytpa.core.data;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.xiaoyu.xytpa.core.data.model.BackPoint;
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

public class BackPointStore {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");
   private final Map<UUID, BackPoint> preTeleports = new ConcurrentHashMap<>();
   private final Gson gson = new Gson();
   private final SaveTracker saveTracker = new SaveTracker();
   private Path preTeleportPath;
   private volatile boolean writeBlocked;
   private volatile LoadFailure loadFailure = LoadFailure.NONE;

   public BackPointStore(Path preTeleportPath) {
      this.preTeleportPath = preTeleportPath;
   }

   /** 启动时切到当前存档的数据文件并重新读盘。 */
   public boolean relocate(Path preTeleportPath) {
      Path target = preTeleportPath.toAbsolutePath().normalize();
      boolean changed = !target.equals(this.preTeleportPath);
      this.preTeleportPath = target;
      if (changed) {
         // 切换存档时先清空旧数据，读取失败也不能沿用上一世界的内存
         this.preTeleports.clear();
         this.saveTracker.reset();
      }
      return this.load();
   }

   /** 最近一次加载失败的原因；加载成功为 NONE。 */
   public LoadFailure loadFailure() {
      return this.loadFailure;
   }

   public BackPoint get(UUID playerId) {
      return this.preTeleports.get(playerId);
   }

   public void put(UUID playerId, BackPoint point) {
      this.preTeleports.put(playerId, point);
   }

   public void remove(UUID playerId) {
      this.preTeleports.remove(playerId);
   }

   /** 仅移除仍指向同一对象的快照。 */
   public boolean removeIfSame(UUID playerId, BackPoint point) {
      return this.preTeleports.remove(playerId, point);
   }

   /** 异步保存；写入在后台线程执行。 */
   public boolean saveAsync() {
      return this.saveAsync(null);
   }

   public boolean saveAsync(SaveCallback callback) {
      if (this.writeBlocked) {
         this.saveTracker.markDirty();
         LOGGER.warn("传送前位置当前不可写，跳过异步保存: {}", this.preTeleportPath);
         notifyCallback(callback, false);
         return false;
      }

      String json;
      try {
         json = this.gson.toJson(this.preTeleports);
      } catch (Exception e) {
         this.saveTracker.markDirty();
         LOGGER.error("序列化传送前位置失败", e);
         notifyCallback(callback, false);
         return false;
      }

      Path target = this.preTeleportPath;
      SaveTracker.SaveAttempt attempt = this.saveTracker.begin();
      boolean submitted = AsyncSaver.submit("传送前位置", () -> {
         boolean written = false;
         try {
            written = JsonStorage.writeAtomic(target, json);
            if (!written) {
               LOGGER.error("异步保存传送前位置失败，保留原文件并等待后续重试: {}", target);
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
         LOGGER.error("传送前位置保存回调执行失败", e);
      }
   }

   /** 同步保存，用于关服。 */
   public boolean saveNow() {
      if (this.writeBlocked) {
         this.saveTracker.markDirty();
         LOGGER.warn("传送前位置当前不可写，跳过同步保存: {}", this.preTeleportPath);
         return false;
      }

      SaveTracker.SaveAttempt attempt = null;
      try {
         String json = this.gson.toJson(this.preTeleports);
         Path target = this.preTeleportPath;
         attempt = this.saveTracker.begin();
         SaveTracker.SaveAttempt activeAttempt = attempt;
         boolean saved = AsyncSaver.submitAndWait("传送前位置", () -> {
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
            LOGGER.error("同步保存传送前位置失败或超时: {}", target);
         }
         return saved;
      } catch (Exception e) {
         if (attempt != null) {
            attempt.failure();
         } else {
            this.saveTracker.markDirty();
         }
         LOGGER.error("保存传送前位置失败", e);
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
         json = JsonStorage.readString(this.preTeleportPath);
      } catch (IOException e) {
         this.writeBlocked = true;
         this.loadFailure = LoadFailure.READ_FAILED;
         LOGGER.error("读取传送前位置 {} 失败，保留原文件并暂停写入", this.preTeleportPath, e);
         return false;
      }

      if (json == null) {
         if (!this.preTeleports.isEmpty()) {
            this.writeBlocked = true;
            this.loadFailure = LoadFailure.MISSING_WITH_DATA;
            LOGGER.error("传送前位置 {} 不存在，保留内存数据并暂停写入", this.preTeleportPath);
            return false;
         }
         this.writeBlocked = false;
         this.loadFailure = LoadFailure.NONE;
         this.preTeleports.clear();
         this.saveTracker.reset();
         return true;
      }

      if (json.isBlank()) {
         return this.handleCorrupt("为空", null);
      }

      try {
         Map<UUID, BackPoint> loaded = this.gson.fromJson(json, (new TypeToken<Map<UUID, BackPoint>>() {}).getType());
         if (loaded == null) {
            return this.handleCorrupt("不是预期的 JSON 对象", null);
         }
         if (hasNullEntry(loaded)) {
            return this.handleCorrupt("包含空值", null);
         }

         this.preTeleports.clear();
         this.preTeleports.putAll(loaded);
         this.writeBlocked = false;
         this.loadFailure = LoadFailure.NONE;
         this.saveTracker.reset();
         return true;
      } catch (Exception e) {
         return this.handleCorrupt("解析失败", e);
      }
   }

   private static boolean hasNullEntry(Map<UUID, BackPoint> map) {
      for (Map.Entry<UUID, BackPoint> entry : map.entrySet()) {
         if (entry.getKey() == null || entry.getValue() == null) {
            return true;
         }
      }
      return false;
   }

   private boolean handleCorrupt(String problem, Exception error) {
      boolean backupFailed = JsonStorage.backupCorrupt(this.preTeleportPath) == null;
      this.writeBlocked = backupFailed;
      this.loadFailure = backupFailed ? LoadFailure.CORRUPT_BACKUP_FAILED : LoadFailure.CORRUPT_BACKED_UP;
      String outcome = backupFailed ? "备份失败，暂停写入" : "已备份，按空数据启动";
      if (error == null) {
         LOGGER.error("传送前位置 {} {}，{}", this.preTeleportPath, problem, outcome);
      } else {
         LOGGER.error("传送前位置 {} {}，{}", this.preTeleportPath, problem, outcome, error);
      }
      this.preTeleports.clear();
      this.saveTracker.reset();
      return false;
   }
}
