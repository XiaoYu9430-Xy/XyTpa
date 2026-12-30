package tpa;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tpa.adapter.ServerPlayerAdapter;
import com.xiaoyu.xytpa.core.api.BackService;
import com.xiaoyu.xytpa.core.api.HomeService;
import com.xiaoyu.xytpa.core.api.LandmarkService;
import com.xiaoyu.xytpa.core.api.PlayerView;
import com.xiaoyu.xytpa.core.api.RequestService;
import com.xiaoyu.xytpa.core.api.RequestPreferenceService;
import com.xiaoyu.xytpa.core.api.TeleportService;
import tpa.chat.Messages;
import tpa.chat.Translations;
import com.xiaoyu.xytpa.core.config.ConfigLoader;
import com.xiaoyu.xytpa.core.config.LegacyDataMigrator;
import com.xiaoyu.xytpa.core.config.DataPathResolver;
import com.xiaoyu.xytpa.core.data.BackPointStore;
import com.xiaoyu.xytpa.core.data.DeathPointStore;
import com.xiaoyu.xytpa.core.data.HomeStore;
import com.xiaoyu.xytpa.core.data.LandmarkStore;
import com.xiaoyu.xytpa.core.data.RequestStore;
import com.xiaoyu.xytpa.core.data.RequestPreferenceStore;
import com.xiaoyu.xytpa.core.data.storage.AsyncSaver;
import com.xiaoyu.xytpa.core.home.HomeServiceImpl;
import com.xiaoyu.xytpa.core.landmark.LandmarkServiceImpl;
import tpa.request.RequestExpiry;
import com.xiaoyu.xytpa.core.request.RequestPreferenceServiceImpl;
import com.xiaoyu.xytpa.core.request.RequestServiceImpl;
import com.xiaoyu.xytpa.core.teleport.BackServiceImpl;
import tpa.teleport.TeleportCountdownService;
import tpa.teleport.TeleportServiceImpl;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.UUID;

/** 服务装配与生命周期。 */
public final class TpaServices {
   public static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");
   public static final Path CONFIG_DIR = FabricLoader.getInstance().getConfigDir().resolve("tpamod");
   private static final Path CONFIG_PATH = CONFIG_DIR.resolve("tpa_config.json");

   private static TpaServices instance;

   private final ConfigLoader configLoader;
   private final LegacyDataMigrator legacyDataMigrator;
   private final RequestService requestService;
   private final RequestPreferenceServiceImpl requestPreferenceService;
   private final RequestExpiry requestExpiry;
   private final HomeServiceImpl homeService;
   private final LandmarkServiceImpl landmarkService;
   private final BackServiceImpl backService;
   private final TeleportCountdownService teleportCountdownService;
   private final ConcurrentLinkedQueue<Runnable> mainThreadTasks = new ConcurrentLinkedQueue<>();
   private TeleportService teleportService;
   private MinecraftServer server;

   private TpaServices() {
      this.configLoader = new ConfigLoader(CONFIG_PATH);
      this.legacyDataMigrator = new LegacyDataMigrator(CONFIG_DIR);
      this.configLoader.load();
      Translations.loadLanguages();
      Messages.setPrefix(this.configLoader.current().chatPrefix);

      this.teleportCountdownService = new TeleportCountdownService();
      this.requestService = new RequestServiceImpl(new RequestStore(), this.configLoader::current);
      this.requestExpiry = new RequestExpiry(this.requestService);
      this.requestPreferenceService = new RequestPreferenceServiceImpl(
         new RequestPreferenceStore(CONFIG_DIR.resolve("request_preferences.json")));
      // 只创建对象，等服务端启动后再确定数据路径
      this.homeService = new HomeServiceImpl(new HomeStore(CONFIG_DIR.resolve("homes.json")),
         this.configLoader, this::teleportService, this::runOnMainThread);
      this.landmarkService = new LandmarkServiceImpl(new LandmarkStore(CONFIG_DIR.resolve("landmarks.json")),
         this.configLoader, this::teleportService, this::runOnMainThread);
      this.backService = new BackServiceImpl(
         new DeathPointStore(CONFIG_DIR.resolve("death_points.json")),
         new BackPointStore(CONFIG_DIR.resolve("pre_teleports.json")),
         this.configLoader, this::teleportService, this::runOnMainThread, this::onlinePlayerView);
   }

   public static TpaServices initialize() {
      if (instance != null) {
         throw new IllegalStateException("TpaServices already initialized");
      }

      instance = new TpaServices();
      return instance;
   }

   public static String mcVersion() {
      return FabricLoader.getInstance().getModContainer("minecraft")
         .map(container -> container.getMetadata().getVersion().getFriendlyString())
         .orElse("unknown");
   }

   public void onServerStarted(MinecraftServer server) {
      this.server = server;
      // 先等上一轮异步写入完成，再读盘；最多等 30 秒，避免坏盘卡死启动
      if (!AsyncSaver.flushUntilDone("服务端启动", 30_000L)) {
         LOGGER.warn("服务端启动时等待上一轮异步保存失败或超时，继续启动");
      }
      // 每次启动都按磁盘配置重新加载
      boolean reloaded = this.configLoader.reload();
      boolean configUsable = reloaded || this.configLoader.isConfigLoaded();
      if (!reloaded) {
         LOGGER.warn(configUsable
            ? "服务端启动时重新读取配置失败，沿用内存中已成功加载的配置"
            : "服务端启动时重新读取配置失败，且没有可用配置，改用旧数据文件");
      }
      this.mainThreadTasks.clear();

      // 数据目录跟随存档：<world>/tpamod
      Path worldData = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().resolve("tpamod");

      try {
         Files.createDirectories(worldData);
      } catch (Exception e) {
         LOGGER.error("创建数据目录 {} 失败", worldData, e);
      }

      String homesConfigured = this.configLoader.current().homesDataPath;
      String landmarksConfigured = this.configLoader.current().landmarksDataPath;
      LegacyDataMigrator.MigrationOutcome homes;
      LegacyDataMigrator.MigrationOutcome landmarks;
      LegacyDataMigrator.MigrationOutcome death;
      LegacyDataMigrator.MigrationOutcome preTeleports;
      LegacyDataMigrator.MigrationOutcome preferences;
      if (!configUsable) {
         // 没有可用配置时不迁移，改用旧文件
         LOGGER.warn("配置加载失败，跳过旧数据迁移，本次继续使用旧数据文件");
         homes = new LegacyDataMigrator.MigrationOutcome(this.legacyDataMigrator.legacyOrDefault("homes.json", worldData));
         landmarks = new LegacyDataMigrator.MigrationOutcome(this.legacyDataMigrator.legacyOrDefault("landmarks.json", worldData));
         death = new LegacyDataMigrator.MigrationOutcome(this.legacyDataMigrator.legacyOrDefault("death_points.json", worldData));
         preTeleports = new LegacyDataMigrator.MigrationOutcome(this.legacyDataMigrator.legacyOrDefault("pre_teleports.json", worldData));
         preferences = new LegacyDataMigrator.MigrationOutcome(this.legacyDataMigrator.legacyOrDefault("request_preferences.json", worldData));
      } else {
         homes = this.legacyDataMigrator.migrateLegacy("homes.json", worldData, LegacyDataMigrator.isCustomPath(homesConfigured));
         landmarks = this.legacyDataMigrator.migrateLegacy("landmarks.json", worldData, LegacyDataMigrator.isCustomPath(landmarksConfigured));
         death = this.legacyDataMigrator.migrateLegacy("death_points.json", worldData, false);
         preTeleports = this.legacyDataMigrator.migrateLegacy("pre_teleports.json", worldData, false);
         preferences = this.legacyDataMigrator.migrateLegacy("request_preferences.json", worldData, false);
      }

      Path homesDefault = worldData.resolve("homes.json");
      Path landmarksDefault = worldData.resolve("landmarks.json");
      Path homesPath = configUsable
         ? DataPathResolver.resolve(homesConfigured, homes.path(), worldData, "homes.json", CONFIG_DIR, CONFIG_PATH)
         : homes.path();
      Path landmarksPath = configUsable
         ? DataPathResolver.resolve(landmarksConfigured, landmarks.path(), worldData, "landmarks.json", CONFIG_DIR, CONFIG_PATH)
         : landmarks.path();
      if (configUsable && homesPath.equals(landmarksPath)) {
         LOGGER.warn("家与地标数据路径相同，均改用默认路径: {}", homesPath);
         homesPath = homesDefault;
         landmarksPath = landmarksDefault;
      }
      List<String> relocationFailures = new ArrayList<>();
      if (!this.homeService.relocate(homesPath, homesDefault)) {
         relocationFailures.add(LegacyDataMigrator.describeRelocationFailure("家数据", homesPath, this.homeService.loadFailure()));
      }
      if (!this.landmarkService.relocate(landmarksPath, landmarksDefault)) {
         relocationFailures.add(LegacyDataMigrator.describeRelocationFailure("地标数据", landmarksPath, this.landmarkService.loadFailure()));
      }
      if (!this.backService.relocateDeathPoints(death.path())) {
         relocationFailures.add(LegacyDataMigrator.describeRelocationFailure("死亡点数据", death.path(), this.backService.deathPointLoadFailure()));
      }
      if (!this.backService.relocatePreTeleports(preTeleports.path())) {
         relocationFailures.add(LegacyDataMigrator.describeRelocationFailure("传送前位置数据", preTeleports.path(), this.backService.backPointLoadFailure()));
      }
      if (!this.requestPreferenceService.relocate(preferences.path())) {
         relocationFailures.add(LegacyDataMigrator.describeRelocationFailure("请求偏好数据", preferences.path(), this.requestPreferenceService.loadFailure()));
      }
      if (!relocationFailures.isEmpty()) {
         LOGGER.warn("启动时数据读取未全部成功：{}（详情见上方错误日志）", String.join("；", relocationFailures));
      }
      Messages.setPrefix(this.configLoader.current().chatPrefix);

      this.teleportService = new TeleportServiceImpl(server, this.backService, this.configLoader, this.teleportCountdownService);
      LOGGER.info("传送服务已设置，数据目录: {}", worldData);
   }

   public void onServerTick(MinecraftServer server) {
      Runnable task;
      while ((task = this.mainThreadTasks.poll()) != null) {
         try {
            task.run();
         } catch (Exception e) {
            LOGGER.error("服务器主线程任务执行失败", e);
         }
      }

      this.requestExpiry.onServerTick(server);
      this.teleportCountdownService.onServerTick(server);
      if (server.getTickCount() % 200 == 0) {
         this.homeService.retrySaveIfDirty();
         this.landmarkService.retrySaveIfDirty();
         this.backService.retrySaveIfDirty();
         this.requestPreferenceService.retrySaveIfDirty();
      }
   }

   public void onServerStopping() {
      // 提交最终快照，再等待写入线程结束
      this.homeService.saveHomesAsync();
      this.landmarkService.saveLandmarksAsync();
      this.backService.saveDeathPointsAsync();
      this.backService.savePreTeleportsAsync();
      this.requestPreferenceService.save();

      if (!AsyncSaver.flush(10000L)) {
         // 写线程是 daemon；超时后剩余写入可能丢失
         LOGGER.error("关服等待异步写入线程结束超时");
      }
      boolean homesSaved = !this.homeService.hasUnsavedData();
      boolean landmarksSaved = !this.landmarkService.hasUnsavedData();
      boolean deathSaved = !this.backService.hasUnsavedData();
      boolean preferencesSaved = !this.requestPreferenceService.hasUnsavedData();
      if (!homesSaved || !landmarksSaved || !deathSaved || !preferencesSaved) {
         LOGGER.error("关服最终保存未全部成功: homes={}, landmarks={}, death/pre={}, preferences={}",
            homesSaved, landmarksSaved, deathSaved, preferencesSaved);
      } else {
         LOGGER.info("TPA Mod 数据已保存");
      }
      this.teleportCountdownService.clear();
      this.requestService.clear();
      this.mainThreadTasks.clear();
   }

   private void runOnMainThread(Runnable task) {
      this.mainThreadTasks.add(task);
   }

   /** 取消该玩家未完成的传送倒计时。 */
   public void cancelPendingTeleport(UUID playerId) {
      this.teleportCountdownService.cancel(playerId);
   }

   /** 玩家退出时清理倒计时、请求冷却与传送冷却记录。 */
   public void clearPlayerState(UUID playerId) {
      this.teleportCountdownService.cancel(playerId);
      this.requestService.clearRequesterState(playerId);
      TeleportService service = this.teleportService;
      if (service != null) {
         service.clearPlayerState(playerId);
      }
   }

   public ConfigLoader configLoader() {
      return this.configLoader;
   }

   public RequestService requestService() {
      return this.requestService;
   }

   public RequestPreferenceService requestPreferenceService() {
      return this.requestPreferenceService;
   }

   public HomeService homeService() {
      return this.homeService;
   }

   public LandmarkService landmarkService() {
      return this.landmarkService;
   }

   public BackService backService() {
      return this.backService;
   }

   /** 服务端未启动时返回 null。 */
   public TeleportService teleportService() {
      return this.teleportService;
   }

   /** 异步回调发送消息时重新解析在线玩家视图，玩家离线则返回 null。 */
   public PlayerView onlinePlayerView(UUID playerId) {
      if (this.server == null || playerId == null) {
         return null;
      }
      ServerPlayer player = this.server.getPlayerList().getPlayer(playerId);
      return player == null ? null : new ServerPlayerAdapter(player);
   }
}
