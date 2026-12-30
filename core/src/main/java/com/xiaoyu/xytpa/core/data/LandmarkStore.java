package com.xiaoyu.xytpa.core.data;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.xiaoyu.xytpa.core.data.model.Landmark;
import com.xiaoyu.xytpa.core.data.storage.AsyncSaver;
import com.xiaoyu.xytpa.core.data.storage.JsonStorage;
import com.xiaoyu.xytpa.core.data.storage.LoadFailure;
import com.xiaoyu.xytpa.core.data.storage.SaveCallback;
import com.xiaoyu.xytpa.core.data.storage.SaveTracker;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class LandmarkStore {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");
   private final Map<String, Landmark> landmarks = new ConcurrentHashMap<>();
   private final Gson gson = new Gson();
   private final SaveTracker saveTracker = new SaveTracker();
   private Path savePath;
   private volatile boolean writeBlocked;
   private volatile LoadFailure loadFailure = LoadFailure.NONE;

   public LandmarkStore(Path savePath) {
      this.savePath = savePath;
   }

   /** 启动时切到当前存档的数据文件并重新读盘。 */
   public boolean relocate(Path savePath) {
      Path target = savePath.toAbsolutePath().normalize();
      boolean changed = !target.equals(this.savePath);
      this.savePath = target;
      if (changed) {
         // 切换存档时先清空旧数据，读取失败也不能沿用上一世界的内存
         this.landmarks.clear();
         this.saveTracker.reset();
      }
      return this.load();
   }

   public Path getPath() {
      return this.savePath;
   }

   /** 最近一次加载失败的原因；加载成功为 NONE。 */
   public LoadFailure loadFailure() {
      return this.loadFailure;
   }

   /** 是否还没有任何地标数据。 */
   public boolean isEmpty() {
      return this.landmarks.isEmpty();
   }

   public boolean containsKey(String name) {
      return this.landmarks.containsKey(name);
   }

   public Landmark get(String name) {
      return this.landmarks.get(name);
   }

   public void put(String name, Landmark landmark) {
      this.landmarks.put(name, landmark);
   }

   public void remove(String name) {
      this.landmarks.remove(name);
   }

   public int size() {
      return this.landmarks.size();
   }

   public Collection<Landmark> values() {
      return this.landmarks.values();
   }

   /** 异步保存；写入在后台线程执行。 */
   public boolean saveAsync() {
      return this.saveAsync(null);
   }

   public boolean saveAsync(SaveCallback callback) {
      if (this.writeBlocked) {
         this.saveTracker.markDirty();
         LOGGER.warn("地标数据当前不可写，跳过异步保存: {}", this.savePath);
         notifyCallback(callback, false);
         return false;
      }

      String json;
      try {
         json = this.gson.toJson(this.landmarks);
      } catch (Exception e) {
         this.saveTracker.markDirty();
         LOGGER.error("序列化地标数据失败", e);
         notifyCallback(callback, false);
         return false;
      }

      Path target = this.savePath;
      SaveTracker.SaveAttempt attempt = this.saveTracker.begin();
      boolean submitted = AsyncSaver.submit("地标数据", () -> {
         boolean written = false;
         try {
            written = JsonStorage.writeAtomic(target, json);
            if (!written) {
               LOGGER.error("异步保存地标数据失败，保留原文件并等待后续重试: {}", target);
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
         LOGGER.error("地标数据保存回调执行失败", e);
      }
   }

   /** 同步保存，用于关服和切换路径。 */
   public boolean saveNow() {
      if (this.writeBlocked) {
         this.saveTracker.markDirty();
         LOGGER.warn("地标数据当前不可写，跳过同步保存: {}", this.savePath);
         return false;
      }

      SaveTracker.SaveAttempt attempt = null;
      try {
         String json = this.gson.toJson(this.landmarks);
         Path target = this.savePath;
         attempt = this.saveTracker.begin();
         SaveTracker.SaveAttempt activeAttempt = attempt;
         boolean saved = AsyncSaver.submitAndWait("地标数据", () -> {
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
            LOGGER.error("同步保存地标数据失败或超时: {}", target);
         }
         return saved;
      } catch (Exception e) {
         if (attempt != null) {
            attempt.failure();
         } else {
            this.saveTracker.markDirty();
         }
         LOGGER.error("保存地标数据失败", e);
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

   /** 读取并解析目标文件，不修改当前状态；失败返回 null。 */
   public Relocation prepareRelocation(Path newPath, boolean allowMissing) {
      Path target = newPath.toAbsolutePath().normalize();
      String json;
      try {
         json = JsonStorage.readString(target);
      } catch (IOException e) {
         LOGGER.error("读取地标数据 {} 失败，保留当前路径与数据", target, e);
         return null;
      }

      Map<String, Landmark> loaded;
      if (json == null) {
         if (!allowMissing) {
            LOGGER.error("地标数据 {} 不存在，保留当前路径与数据", target);
            return null;
         }
         loaded = new ConcurrentHashMap<>();
      } else if (json.isBlank()) {
         LOGGER.error("地标数据 {} 为空，保留当前路径与数据", target);
         return null;
      } else {
         try {
            Type type = (new TypeToken<Map<String, Landmark>>() {}).getType();
            loaded = this.gson.fromJson(json, type);
            if (loaded == null || hasNullEntry(loaded)) {
               LOGGER.error("地标数据 {} 含空条目或不是预期的 JSON 对象，保留当前路径与数据", target);
               return null;
            }
         } catch (Exception e) {
            LOGGER.error("解析地标数据 {} 失败，保留当前路径与数据", target, e);
            return null;
         }
      }

      return new Relocation(target, loaded);
   }


   private static boolean hasNullEntry(Map<String, Landmark> map) {
      for (Map.Entry<String, Landmark> entry : map.entrySet()) {
         if (entry.getKey() == null || entry.getValue() == null) {
            return true;
         }
      }
      return false;
   }

   /** 提交 prepareRelocation 的结果。 */
   public void applyRelocation(Relocation relocation) {
      Map<String, Landmark> snapshot = new ConcurrentHashMap<>(relocation.landmarks);
      this.landmarks.clear();
      this.landmarks.putAll(snapshot);
      this.savePath = relocation.path;
      this.writeBlocked = false;
      this.loadFailure = LoadFailure.NONE;
      this.saveTracker.reset();
   }

   public boolean load() {
      String json;
      try {
         json = JsonStorage.readString(this.savePath);
      } catch (IOException e) {
         this.writeBlocked = true;
         this.loadFailure = LoadFailure.READ_FAILED;
         LOGGER.error("读取地标数据 {} 失败，保留原文件并暂停写入", this.savePath, e);
         return false;
      }

      if (json == null) {
         if (!this.landmarks.isEmpty()) {
            this.writeBlocked = true;
            this.loadFailure = LoadFailure.MISSING_WITH_DATA;
            LOGGER.error("地标数据 {} 不存在，保留内存数据并暂停写入", this.savePath);
            return false;
         }
         this.writeBlocked = false;
         this.loadFailure = LoadFailure.NONE;
         this.landmarks.clear();
         this.saveTracker.reset();
         return true;
      }

      if (json.isBlank()) {
         return this.handleCorrupt("为空", null);
      }

      try {
         Type type = (new TypeToken<Map<String, Landmark>>() {}).getType();
         Map<String, Landmark> loaded = this.gson.fromJson(json, type);
         if (loaded == null) {
            return this.handleCorrupt("不是预期的 JSON 对象", null);
         }
         if (hasNullEntry(loaded)) {
            return this.handleCorrupt("包含空值", null);
         }

         this.landmarks.clear();
         this.landmarks.putAll(loaded);
         this.writeBlocked = false;
         this.loadFailure = LoadFailure.NONE;
         this.saveTracker.reset();
         return true;
      } catch (Exception e) {
         return this.handleCorrupt("解析失败", e);
      }
   }

   private boolean handleCorrupt(String problem, Exception error) {
      boolean backupFailed = JsonStorage.backupCorrupt(this.savePath) == null;
      this.writeBlocked = backupFailed;
      this.loadFailure = backupFailed ? LoadFailure.CORRUPT_BACKUP_FAILED : LoadFailure.CORRUPT_BACKED_UP;
      String outcome = backupFailed ? "备份失败，暂停写入" : "已备份，按空数据启动";
      if (error == null) {
         LOGGER.error("地标数据 {} {}，{}", this.savePath, problem, outcome);
      } else {
         LOGGER.error("地标数据 {} {}，{}", this.savePath, problem, outcome, error);
      }
      this.landmarks.clear();
      this.saveTracker.reset();
      return false;
   }

   public static final class Relocation {
      private final Path path;
      private final Map<String, Landmark> landmarks;

      private Relocation(Path path, Map<String, Landmark> landmarks) {
         this.path = path;
         this.landmarks = landmarks;
      }
   }
}
