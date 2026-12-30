package com.xiaoyu.xytpa.core.data;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.xiaoyu.xytpa.core.data.model.Home;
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

public class HomeStore {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");
   private final Map<UUID, Map<String, Home>> homes = new ConcurrentHashMap<>();
   private final Gson gson = new Gson();
   private final SaveTracker saveTracker = new SaveTracker();
   private Path savePath;
   private volatile boolean writeBlocked;
   private volatile LoadFailure loadFailure = LoadFailure.NONE;

   public HomeStore(Path savePath) {
      this.savePath = savePath;
   }

   /** 启动时切到当前存档的数据文件并重新读盘。 */
   public boolean relocate(Path savePath) {
      Path target = savePath.toAbsolutePath().normalize();
      boolean changed = !target.equals(this.savePath);
      this.savePath = target;
      if (changed) {
         // 切换存档时先清空旧数据，读取失败也不能沿用上一世界的内存
         this.homes.clear();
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

   /** 是否还没有任何家数据。 */
   public boolean isEmpty() {
      return this.homes.isEmpty();
   }

   public Map<String, Home> getHomes(UUID playerId) {
      return this.homes.get(playerId);
   }

   public Map<String, Home> getOrCreateHomes(UUID playerId) {
      return this.homes.computeIfAbsent(playerId, k -> new ConcurrentHashMap<>());
   }

   public void removePlayer(UUID playerId) {
      this.homes.remove(playerId);
   }

   /** 异步保存；写入在后台线程执行。 */
   public boolean saveAsync() {
      return this.saveAsync(null);
   }

   /** 带完成回调的异步保存；回调只会执行一次。 */
   public boolean saveAsync(SaveCallback callback) {
      if (this.writeBlocked) {
         this.saveTracker.markDirty();
         LOGGER.warn("家数据当前不可写，跳过异步保存: {}", this.savePath);
         notifyCallback(callback, false);
         return false;
      }

      String json;
      try {
         json = this.gson.toJson(this.homes);
      } catch (Exception e) {
         this.saveTracker.markDirty();
         LOGGER.error("序列化家数据失败", e);
         notifyCallback(callback, false);
         return false;
      }

      Path target = this.savePath;
      SaveTracker.SaveAttempt attempt = this.saveTracker.begin();
      boolean submitted = AsyncSaver.submit("家数据", () -> {
         boolean written = false;
         try {
            written = JsonStorage.writeAtomic(target, json);
            if (!written) {
               LOGGER.error("异步保存家数据失败，保留原文件并等待后续重试: {}", target);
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
         LOGGER.error("家数据保存回调执行失败", e);
      }
   }

   /** 同步保存，用于关服和切换路径。 */
   public boolean saveNow() {
      if (this.writeBlocked) {
         this.saveTracker.markDirty();
         LOGGER.warn("家数据当前不可写，跳过同步保存: {}", this.savePath);
         return false;
      }

      SaveTracker.SaveAttempt attempt = null;
      try {
         String json = this.gson.toJson(this.homes);
         Path target = this.savePath;
         attempt = this.saveTracker.begin();
         SaveTracker.SaveAttempt activeAttempt = attempt;
         boolean saved = AsyncSaver.submitAndWait("家数据", () -> {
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
            LOGGER.error("同步保存家数据失败或超时: {}", target);
         }
         return saved;
      } catch (Exception e) {
         if (attempt != null) {
            attempt.failure();
         } else {
            this.saveTracker.markDirty();
         }
         LOGGER.error("保存家数据失败", e);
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
         LOGGER.error("读取家数据 {} 失败，保留当前路径与数据", target, e);
         return null;
      }

      Map<UUID, Map<String, Home>> loaded;
      if (json == null) {
         if (!allowMissing) {
            LOGGER.error("家数据 {} 不存在，保留当前路径与数据", target);
            return null;
         }
         loaded = new ConcurrentHashMap<>();
      } else if (json.isBlank()) {
         LOGGER.error("家数据 {} 为空，保留当前路径与数据", target);
         return null;
      } else {
         try {
            loaded = this.gson
               .fromJson(json, (new TypeToken<Map<UUID, Map<String, Home>>>() {}).getType());
            if (loaded == null || hasNullEntry(loaded)) {
               LOGGER.error("家数据 {} 含空条目或不是预期的 JSON 对象，保留当前路径与数据", target);
               return null;
            }
         } catch (Exception e) {
            LOGGER.error("解析家数据 {} 失败，保留当前路径与数据", target, e);
            return null;
         }
      }

      return new Relocation(target, toConcurrent(loaded));
   }


   private static boolean hasNullEntry(Map<UUID, Map<String, Home>> map) {
      for (Map.Entry<UUID, Map<String, Home>> outer : map.entrySet()) {
         Map<String, Home> homes = outer.getValue();
         if (outer.getKey() == null || homes == null) {
            return true;
         }
         for (Map.Entry<String, Home> entry : homes.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
               return true;
            }
         }
      }
      return false;
   }

   /** 提交 prepareRelocation 的结果。 */
   public void applyRelocation(Relocation relocation) {
      Map<UUID, Map<String, Home>> snapshot = toConcurrent(relocation.homes);
      this.homes.clear();
      this.homes.putAll(snapshot);
      this.savePath = relocation.path;
      this.writeBlocked = false;
      this.loadFailure = LoadFailure.NONE;
      this.saveTracker.reset();
   }

   /** Gson 反序列化出来的是 LinkedHashMap，统一重建为可并发读写的嵌套 Map。 */
   private static Map<UUID, Map<String, Home>> toConcurrent(Map<UUID, Map<String, Home>> loaded) {
      Map<UUID, Map<String, Home>> result = new ConcurrentHashMap<>();
      for (Map.Entry<UUID, Map<String, Home>> entry : loaded.entrySet()) {
         result.put(entry.getKey(), new ConcurrentHashMap<>(entry.getValue()));
      }
      return result;
   }

   public boolean load() {
      String json;
      try {
         json = JsonStorage.readString(this.savePath);
      } catch (IOException e) {
         this.writeBlocked = true;
         this.loadFailure = LoadFailure.READ_FAILED;
         LOGGER.error("读取家数据 {} 失败，保留原文件并暂停写入", this.savePath, e);
         return false;
      }

      if (json == null) {
         if (!this.homes.isEmpty()) {
            this.writeBlocked = true;
            this.loadFailure = LoadFailure.MISSING_WITH_DATA;
            LOGGER.error("家数据 {} 不存在，保留内存数据并暂停写入", this.savePath);
            return false;
         }
         this.writeBlocked = false;
         this.loadFailure = LoadFailure.NONE;
         this.homes.clear();
         this.saveTracker.reset();
         return true;
      }

      if (json.isBlank()) {
         return this.handleCorrupt("为空", null);
      }

      try {
         Map<UUID, Map<String, Home>> loaded = this.gson
            .fromJson(json, (new TypeToken<Map<UUID, Map<String, Home>>>() {}).getType());
         if (loaded == null) {
            return this.handleCorrupt("不是预期的 JSON 对象", null);
         }
         if (hasNullEntry(loaded)) {
            return this.handleCorrupt("含空条目", null);
         }

         this.homes.clear();
         this.homes.putAll(toConcurrent(loaded));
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
         LOGGER.error("家数据 {} {}，{}", this.savePath, problem, outcome);
      } else {
         LOGGER.error("家数据 {} {}，{}", this.savePath, problem, outcome, error);
      }
      this.homes.clear();
      this.saveTracker.reset();
      return false;
   }

   public static final class Relocation {
      private final Path path;
      private final Map<UUID, Map<String, Home>> homes;

      private Relocation(Path path, Map<UUID, Map<String, Home>> homes) {
         this.path = path;
         this.homes = homes;
      }
   }
}
