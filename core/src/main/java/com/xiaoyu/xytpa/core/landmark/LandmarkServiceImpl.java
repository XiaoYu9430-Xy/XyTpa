package com.xiaoyu.xytpa.core.landmark;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.xiaoyu.xytpa.core.api.LandmarkService;
import com.xiaoyu.xytpa.core.api.ReloadPlan;
import com.xiaoyu.xytpa.core.api.ReloadResult;
import com.xiaoyu.xytpa.core.api.PlayerView;
import com.xiaoyu.xytpa.core.api.TeleportMode;
import com.xiaoyu.xytpa.core.api.TeleportService;
import com.xiaoyu.xytpa.core.config.ConfigLoader;
import com.xiaoyu.xytpa.core.config.DataPaths;
import com.xiaoyu.xytpa.core.data.LandmarkStore;
import com.xiaoyu.xytpa.core.data.model.Landmark;
import com.xiaoyu.xytpa.core.data.storage.AsyncSaver;
import com.xiaoyu.xytpa.core.data.storage.LoadFailure;
import com.xiaoyu.xytpa.core.teleport.TeleportPolicy;
import com.xiaoyu.xytpa.core.util.NameValidator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class LandmarkServiceImpl implements LandmarkService {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");

   private final LandmarkStore store;
   private final ConfigLoader configLoader;
   private final Supplier<TeleportService> teleportService;
   private final Consumer<Runnable> mainThreadExecutor;
   private Path defaultSavePath;

   public LandmarkServiceImpl(LandmarkStore store, ConfigLoader configLoader, Supplier<TeleportService> teleportService,
                              Consumer<Runnable> mainThreadExecutor) {
      this.store = store;
      this.configLoader = configLoader;
      this.teleportService = teleportService;
      this.mainThreadExecutor = mainThreadExecutor;
   }

   @Override
   public ReloadPlan prepareReload(String configuredPath) {
      Path target = this.resolveTarget(configuredPath);
      Path current = this.store.getPath();
      if (target == null) {
         return ReloadPlan.failure(ReloadResult.INVALID_PATH);
      }

      if (!AsyncSaver.flush(5000L)) {
         LOGGER.error("重新加载地标数据前等待异步保存超时");
         return ReloadPlan.failure(ReloadResult.ASYNC_FLUSH_TIMEOUT);
      }

      // 先保存未落盘的数据，避免切换路径前丢失或磁盘旧内容覆盖内存
      if (this.store.hasUnsavedData() && !this.store.saveNow()) {
         LOGGER.error("切换地标数据路径前保存失败，保留当前路径与数据");
         return ReloadPlan.failure(ReloadResult.OLD_SAVE_FAILED);
      }

      boolean allowMissing = false;
      if (!Files.exists(target)) {
         // 路径未变且数据为空时允许重载；其它缺失情况视为失败
         allowMissing = target.equals(current) && this.store.isEmpty();
         if (!allowMissing) {
            LOGGER.warn("地标数据路径 {} 不存在，保留当前路径 {}", target, current);
            return ReloadPlan.failure(ReloadResult.MISSING_FILE);
         }
      } else if (!Files.isRegularFile(target)) {
         LOGGER.warn("地标数据路径 {} 不是普通文件，保留当前路径 {}", target, current);
         return ReloadPlan.failure(ReloadResult.MISSING_FILE);
      }

      LandmarkStore.Relocation relocation = this.store.prepareRelocation(target, allowMissing);
      if (relocation == null) {
         LOGGER.error("重新读取地标数据 {} 失败，保留当前路径 {} 与内存数据", target, current);
         return ReloadPlan.failure(ReloadResult.LOAD_FAILED);
      }
      return ReloadPlan.success(() -> this.store.applyRelocation(relocation));
   }

   private Path resolveTarget(String configured) {
      if (configured != null && !configured.isBlank()) {
         Path worldData = this.defaultSavePath != null ? this.defaultSavePath.getParent() : null;
         Path resolved = DataPaths.resolve(worldData, configured, "landmarks.json", this.configLoader.configDir());
         if (resolved == null) {
            LOGGER.warn("地标数据路径不合法或不在允许目录内，保留当前路径: {}", configured);
            return null;
         }
         if (DataPaths.isReserved(worldData, resolved, this.configLoader.path(), this.configLoader.configDir())) {
            LOGGER.warn("地标数据路径指向保留文件，保留当前路径: {}", configured);
            return null;
         }
         return resolved;
      }

      return this.defaultSavePath != null ? this.defaultSavePath : this.store.getPath();
   }

   /** 启动时切到当前存档并按配置路径读盘。 */
   public boolean relocate(Path savePath, Path defaultSavePath) {
      this.defaultSavePath = defaultSavePath.toAbsolutePath().normalize();
      return this.store.relocate(savePath);
   }

   public LoadFailure loadFailure() {
      return this.store.loadFailure();
   }

   @Override
   public boolean setLandmark(PlayerView player, String landmarkName) {
      if (!NameValidator.isValid(landmarkName)) {
         player.sendMessage("tpamod.landmark.invalid_name");
         return false;
      }

      String normalizedName = NameValidator.normalize(landmarkName);
      boolean isUpdate = this.store.containsKey(normalizedName);
      int maxLandmarks = this.configLoader.current().maxLandmarks;
      if (!isUpdate && this.store.size() >= maxLandmarks) {
         player.sendMessage("tpamod.landmark.max_limit", maxLandmarks);
         return false;
      }

      String displayName = landmarkName.trim();
      Landmark landmark = new Landmark(
         displayName,
         player.getUuid().toString(),
         player.getName(),
         player.getWorldIdentifier(),
         player.getX(),
         player.getY(),
         player.getZ(),
         player.getYaw(),
         player.getPitch()
      );
      this.store.put(normalizedName, landmark);
      String successKey = isUpdate ? "tpamod.landmark.updated" : "tpamod.landmark.set";
      this.store.saveAsync(success -> this.runOnMainThread(() -> {
         if (success) {
            player.sendMessage(successKey, displayName);
         } else {
            player.sendMessage("tpamod.error.save_failed");
         }
      }));
      return true;
   }

   @Override
   public boolean teleportLandmark(PlayerView player, String landmarkName) {
      if (!this.configLoader.current().landmarkEnabled) {
         player.sendMessage("tpamod.landmark.disabled");
         return false;
      }

      Landmark landmark = this.getLandmark(landmarkName);
      if (landmark == null) {
         player.sendMessage("tpamod.landmark.not_exist", landmarkName);
         return false;
      }

      TeleportService service = this.teleportService.get();
      if (service == null) {
         player.sendMessage("tpamod.error.internal");
         return false;
      }

      service.teleport(player, landmark.world, landmark.x, landmark.y, landmark.z, landmark.yaw, landmark.pitch,
         TeleportMode.LANDMARK, (result, current) -> {
            if (result.success()) {
               PlayerView view = current != null ? current : player;
               view.sendMessage("tpamod.landmark.teleport_success", landmark.name);
            } else if (current != null) {
               current.sendMessage(TeleportPolicy.failureMessageKey(result.failure()));
            }
         });
      return true;
   }

   @Override
   public boolean deleteLandmark(PlayerView player, String landmarkName) {
      String normalizedName = NameValidator.normalize(landmarkName);
      if (this.store.containsKey(normalizedName)) {
         this.store.remove(normalizedName);
         String displayName = landmarkName.trim();
         this.store.saveAsync(success -> this.runOnMainThread(() -> {
            if (success) {
               player.sendMessage("tpamod.landmark.deleted", displayName);
            } else {
               player.sendMessage("tpamod.error.save_failed");
            }
         }));
         return true;
      }

      player.sendMessage("tpamod.landmark.not_exist", landmarkName);
      return false;
   }

   public Landmark getLandmark(String landmarkName) {
      return this.store.get(NameValidator.normalize(landmarkName));
   }

   /** 展示名，按拼音排序。 */
   @Override
   public List<String> getLandmarkNames() {
      List<String> names = new ArrayList<>(this.store.size());
      for (Landmark landmark : this.store.values()) {
         if (landmark != null && landmark.name != null) {
            names.add(landmark.name);
         }
      }

      return NameValidator.sorted(names);
   }

   @Override
   public List<String> getLandmarkNamesForTabComplete(String input) {
      List<String> all = this.getLandmarkNames();
      if (input != null && !input.isEmpty()) {
         String lowerInput = input.toLowerCase(Locale.ROOT);
         List<String> filtered = new ArrayList<>();

         for (String name : all) {
            if (name.toLowerCase(Locale.ROOT).startsWith(lowerInput)) {
               filtered.add(name);
            }
         }

         return filtered;
      }

      return all;
   }

   @Override
   public int getLandmarkCount() {
      return this.store.size();
   }

   @Override
   public int getMaxLandmarks() {
      return this.configLoader.current().maxLandmarks;
   }

   @Override
   public boolean saveLandmarksNow() {
      return this.store.saveNow();
   }

   @Override
   public boolean saveLandmarksAsync() {
      return this.store.saveAsync();
   }

   @Override
   public boolean hasUnsavedData() {
      return this.store.hasUnsavedData();
   }

   @Override
   public boolean retrySaveIfDirty() {
      return this.store.retrySaveIfDirty();
   }

   private void runOnMainThread(Runnable task) {
      this.mainThreadExecutor.accept(task);
   }
}
