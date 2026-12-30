package com.xiaoyu.xytpa.core.home;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.xiaoyu.xytpa.core.api.HomeService;
import com.xiaoyu.xytpa.core.api.ReloadPlan;
import com.xiaoyu.xytpa.core.api.ReloadResult;
import com.xiaoyu.xytpa.core.api.PlayerView;
import com.xiaoyu.xytpa.core.api.TeleportMode;
import com.xiaoyu.xytpa.core.api.TeleportService;
import com.xiaoyu.xytpa.core.config.ConfigLoader;
import com.xiaoyu.xytpa.core.config.DataPaths;
import com.xiaoyu.xytpa.core.data.HomeStore;
import com.xiaoyu.xytpa.core.data.model.Home;
import com.xiaoyu.xytpa.core.data.storage.AsyncSaver;
import com.xiaoyu.xytpa.core.data.storage.LoadFailure;
import com.xiaoyu.xytpa.core.teleport.TeleportPolicy;
import com.xiaoyu.xytpa.core.util.NameValidator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class HomeServiceImpl implements HomeService {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");

   private final HomeStore store;
   private final ConfigLoader configLoader;
   private final Supplier<TeleportService> teleportService;
   private final Consumer<Runnable> mainThreadExecutor;
   private Path defaultSavePath;

   public HomeServiceImpl(HomeStore store, ConfigLoader configLoader, Supplier<TeleportService> teleportService,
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
         LOGGER.error("重新加载家数据前等待异步保存超时");
         return ReloadPlan.failure(ReloadResult.ASYNC_FLUSH_TIMEOUT);
      }

      // 先保存未落盘的数据，避免切换路径前丢失或磁盘旧内容覆盖内存
      if (this.store.hasUnsavedData() && !this.store.saveNow()) {
         LOGGER.error("切换家数据路径前保存失败，保留当前路径与数据");
         return ReloadPlan.failure(ReloadResult.OLD_SAVE_FAILED);
      }

      boolean allowMissing = false;
      if (!Files.exists(target)) {
         // 路径未变且数据为空时允许重载；其它缺失情况视为失败
         allowMissing = target.equals(current) && this.store.isEmpty();
         if (!allowMissing) {
            LOGGER.warn("家数据路径 {} 不存在，保留当前路径 {}", target, current);
            return ReloadPlan.failure(ReloadResult.MISSING_FILE);
         }
      } else if (!Files.isRegularFile(target)) {
         LOGGER.warn("家数据路径 {} 不是普通文件，保留当前路径 {}", target, current);
         return ReloadPlan.failure(ReloadResult.MISSING_FILE);
      }

      HomeStore.Relocation relocation = this.store.prepareRelocation(target, allowMissing);
      if (relocation == null) {
         LOGGER.error("重新读取家数据 {} 失败，保留当前路径 {} 与内存数据", target, current);
         return ReloadPlan.failure(ReloadResult.LOAD_FAILED);
      }
      return ReloadPlan.success(() -> this.store.applyRelocation(relocation));
   }

   private Path resolveTarget(String configured) {
      if (configured != null && !configured.isBlank()) {
         Path worldData = this.defaultSavePath != null ? this.defaultSavePath.getParent() : null;
         Path resolved = DataPaths.resolve(worldData, configured, "homes.json", this.configLoader.configDir());
         if (resolved == null) {
            LOGGER.warn("家数据路径不合法或不在允许目录内，保留当前路径: {}", configured);
            return null;
         }
         if (DataPaths.isReserved(worldData, resolved, this.configLoader.path(), this.configLoader.configDir())) {
            LOGGER.warn("家数据路径指向保留文件，保留当前路径: {}", configured);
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
   public boolean setHome(PlayerView player, String homeName) {
      if (!NameValidator.isValid(homeName)) {
         player.sendMessage("tpamod.home.invalid_name");
         return false;
      }

      UUID playerId = player.getUuid();
      Map<String, Home> playerHomes = this.store.getOrCreateHomes(playerId);
      int maxHomes = this.configLoader.current().maxHomesPerPlayer;
      String normalizedName = NameValidator.normalize(homeName);
      if (playerHomes.size() >= maxHomes && !playerHomes.containsKey(normalizedName)) {
         player.sendMessage("tpamod.home.max_limit", maxHomes);
         return false;
      }

      String displayName = NameValidator.display(homeName);
      Home home = new Home(displayName, player.getWorldIdentifier(), player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch());
      boolean isUpdate = playerHomes.containsKey(normalizedName);
      playerHomes.put(normalizedName, home);
      String successKey = isUpdate ? "tpamod.home.updated" : "tpamod.home.set";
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
   public boolean teleportHome(PlayerView player, String homeName) {
      if (!this.configLoader.current().homeEnabled) {
         player.sendMessage("tpamod.home.disabled");
         return false;
      }

      Home home = this.getHome(player, homeName);
      if (home == null) {
         player.sendMessage("tpamod.home.not_exist", homeName);
         return false;
      }

      TeleportService service = this.teleportService.get();
      if (service == null) {
         player.sendMessage("tpamod.error.internal");
         return false;
      }

      service.teleport(player, home.world, home.x, home.y, home.z, home.yaw, home.pitch, TeleportMode.HOME,
         (result, current) -> {
            if (result.success()) {
               PlayerView view = current != null ? current : player;
               view.sendMessage("tpamod.home.teleport_success", homeName);
            } else if (current != null) {
               current.sendMessage(TeleportPolicy.failureMessageKey(result.failure()));
            }
         });
      return true;
   }

   @Override
   public boolean deleteHome(PlayerView player, String homeName) {
      String normalizedName = NameValidator.normalize(homeName);
      Map<String, Home> playerHomes = this.store.getHomes(player.getUuid());
      if (playerHomes != null && playerHomes.containsKey(normalizedName)) {
         playerHomes.remove(normalizedName);
         if (playerHomes.isEmpty()) {
            this.store.removePlayer(player.getUuid());
         }

         this.store.saveAsync(success -> this.runOnMainThread(() -> {
            if (success) {
               player.sendMessage("tpamod.home.deleted", homeName);
            } else {
               player.sendMessage("tpamod.error.save_failed");
            }
         }));
         return true;
      }

      player.sendMessage("tpamod.home.not_exist", homeName);
      return false;
   }

   public Home getHome(PlayerView player, String homeName) {
      Map<String, Home> playerHomes = this.store.getHomes(player.getUuid());
      return playerHomes != null ? playerHomes.get(NameValidator.normalize(homeName)) : null;
   }

   /** 展示名，按拼音排序。 */
   @Override
   public List<String> getHomeNames(PlayerView player) {
      Map<String, Home> playerHomes = this.store.getHomes(player.getUuid());
      if (playerHomes == null) {
         return Collections.emptyList();
      }

      List<String> names = new ArrayList<>(playerHomes.size());
      for (Map.Entry<String, Home> entry : playerHomes.entrySet()) {
         Home home = entry.getValue();
         String display = home == null ? null : home.name;
         // 旧数据没有 name 字段，用键名
         names.add(display == null || display.isBlank() ? entry.getKey() : display);
      }

      return NameValidator.sorted(names);
   }

   @Override
   public List<String> getHomeNamesForTabComplete(PlayerView player, String input) {
      List<String> allHomes = this.getHomeNames(player);
      if (input != null && !input.isEmpty()) {
         String lowerInput = input.toLowerCase(Locale.ROOT);
         List<String> filtered = new ArrayList<>();

         for (String home : allHomes) {
            if (home.toLowerCase(Locale.ROOT).startsWith(lowerInput)) {
               filtered.add(home);
            }
         }

         return filtered;
      }

      return allHomes;
   }

   @Override
   public int getMaxHomesPerPlayer() {
      return this.configLoader.current().maxHomesPerPlayer;
   }

   @Override
   public boolean saveHomesNow() {
      return this.store.saveNow();
   }

   @Override
   public boolean saveHomesAsync() {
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
