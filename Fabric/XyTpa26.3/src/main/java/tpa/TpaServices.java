package tpa;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tpa.adapter.ServerPlayerAdapter;
import tpa.api.BackService;
import tpa.api.HomeService;
import tpa.api.LandmarkService;
import tpa.api.PlayerView;
import tpa.api.RequestService;
import tpa.api.RequestPreferenceService;
import tpa.api.TeleportService;
import tpa.chat.Messages;
import tpa.chat.Translations;
import tpa.config.ConfigLoader;
import tpa.config.DataPaths;
import tpa.data.BackPointStore;
import tpa.data.DeathPointStore;
import tpa.data.HomeStore;
import tpa.data.LandmarkStore;
import tpa.data.RequestStore;
import tpa.data.RequestPreferenceStore;
import tpa.data.storage.AsyncSaver;
import tpa.data.storage.JsonStorage;
import tpa.data.storage.LoadFailure;
import tpa.home.HomeServiceImpl;
import tpa.landmark.LandmarkServiceImpl;
import tpa.request.RequestExpiry;
import tpa.request.RequestPreferenceServiceImpl;
import tpa.request.RequestServiceImpl;
import tpa.teleport.BackServiceImpl;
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
   private static final String MIGRATION_MARKER_PREFIX = ".legacy-data-migrated-";

   private static TpaServices instance;

   private final ConfigLoader configLoader;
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
      MigrationOutcome homes;
      MigrationOutcome landmarks;
      MigrationOutcome death;
      MigrationOutcome preTeleports;
      MigrationOutcome preferences;
      if (!configUsable) {
         // 没有可用配置时不迁移，改用旧文件
         LOGGER.warn("配置加载失败，跳过旧数据迁移，本次继续使用旧数据文件");
         homes = new MigrationOutcome(legacyOrDefault("homes.json", worldData));
         landmarks = new MigrationOutcome(legacyOrDefault("landmarks.json", worldData));
         death = new MigrationOutcome(legacyOrDefault("death_points.json", worldData));
         preTeleports = new MigrationOutcome(legacyOrDefault("pre_teleports.json", worldData));
         preferences = new MigrationOutcome(legacyOrDefault("request_preferences.json", worldData));
      } else {
         homes = migrateLegacy("homes.json", worldData, isCustomPath(homesConfigured));
         landmarks = migrateLegacy("landmarks.json", worldData, isCustomPath(landmarksConfigured));
         death = migrateLegacy("death_points.json", worldData, false);
         preTeleports = migrateLegacy("pre_teleports.json", worldData, false);
         preferences = migrateLegacy("request_preferences.json", worldData, false);
      }

      Path homesDefault = worldData.resolve("homes.json");
      Path landmarksDefault = worldData.resolve("landmarks.json");
      Path homesPath = configUsable
         ? resolveDataPath(homesConfigured, homes.path(), worldData, "homes.json")
         : homes.path();
      Path landmarksPath = configUsable
         ? resolveDataPath(landmarksConfigured, landmarks.path(), worldData, "landmarks.json")
         : landmarks.path();
      if (configUsable && homesPath.equals(landmarksPath)) {
         LOGGER.warn("家与地标数据路径相同，均改用默认路径: {}", homesPath);
         homesPath = homesDefault;
         landmarksPath = landmarksDefault;
      }
      List<String> relocationFailures = new ArrayList<>();
      if (!this.homeService.relocate(homesPath, homesDefault)) {
         relocationFailures.add(describeRelocationFailure("家数据", homesPath, this.homeService.loadFailure()));
      }
      if (!this.landmarkService.relocate(landmarksPath, landmarksDefault)) {
         relocationFailures.add(describeRelocationFailure("地标数据", landmarksPath, this.landmarkService.loadFailure()));
      }
      if (!this.backService.relocateDeathPoints(death.path())) {
         relocationFailures.add(describeRelocationFailure("死亡点数据", death.path(), this.backService.deathPointLoadFailure()));
      }
      if (!this.backService.relocatePreTeleports(preTeleports.path())) {
         relocationFailures.add(describeRelocationFailure("传送前位置数据", preTeleports.path(), this.backService.backPointLoadFailure()));
      }
      if (!this.requestPreferenceService.relocate(preferences.path())) {
         relocationFailures.add(describeRelocationFailure("请求偏好数据", preferences.path(), this.requestPreferenceService.loadFailure()));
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

   /** 解析数据文件的实际路径；配置留空时用默认路径，配置非法或越界时告警并回退。 */
   private static Path resolveDataPath(String configured, Path fallback, Path worldData, String fileName) {
      if (configured == null || configured.isBlank()) {
         return fallback;
      }
      Path resolved = DataPaths.resolve(worldData, configured, fileName);
      if (resolved == null) {
         LOGGER.warn("配置的数据路径不合法或不在允许目录内，改用默认路径: {}", configured);
         return fallback;
      }
      if (DataPaths.isReserved(worldData, resolved, CONFIG_PATH)) {
         LOGGER.warn("配置的数据路径指向保留文件，改用默认路径: {}", configured);
         return fallback;
      }
      return resolved;
   }

   private static Path legacyOrDefault(String fileName, Path worldData) {
      Path legacy = CONFIG_DIR.resolve(fileName);
      return Files.isRegularFile(legacy) ? legacy : worldData.resolve(fileName);
   }

   private static boolean isCustomPath(String configured) {
      return configured != null && !configured.isBlank();
   }

   private static String describeRelocationFailure(String label, Path path, LoadFailure failure) {
      String reason = switch (failure) {
         case READ_FAILED -> "读取失败，已暂停写入";
         case MISSING_WITH_DATA -> "数据文件缺失，保留内存数据并暂停写入";
         case CORRUPT_BACKED_UP -> "内容损坏，已备份并按空数据启动";
         case CORRUPT_BACKUP_FAILED -> "内容损坏，备份失败，已暂停写入";
         case NONE -> "加载失败";
      };
      return label + "(" + path + ")：" + reason;
   }

   /** 把旧全局文件一次性迁移到当前存档目录，每个文件成功后写标记。 */
   private static MigrationOutcome migrateLegacy(String fileName, Path worldData, boolean skipForCustomPath) {
      Path target = worldData.resolve(fileName);
      if (skipForCustomPath) {
         return new MigrationOutcome(target);
      }

      Path legacy = CONFIG_DIR.resolve(fileName);
      Path marker = CONFIG_DIR.resolve(MIGRATION_MARKER_PREFIX + fileName);
      if (Files.exists(marker)) {
         return new MigrationOutcome(target);
      }

      if (Files.isRegularFile(legacy)) {
         if (!Files.isRegularFile(target)) {
            try {
               String json = JsonStorage.readString(legacy);
               if (json == null) {
                  return new MigrationOutcome(target);
               }
               if (!JsonStorage.writeAtomic(target, json)) {
                  LOGGER.error("迁移旧数据 {} 到 {} 失败，继续使用旧文件", legacy, target);
                  return new MigrationOutcome(legacy);
               }
               LOGGER.info("已把旧数据 {} 迁移到 {}", legacy, target);
            } catch (Exception e) {
               LOGGER.error("迁移旧数据 {} 到 {} 失败，继续使用旧文件", legacy, target, e);
               return new MigrationOutcome(legacy);
            }
         }

         try {
            if (!JsonStorage.writeAtomic(marker, "legacy data migration completed\n")) {
               LOGGER.warn("写入旧数据迁移标记 {} 失败，下次启动会再次检查", marker);
            }
         } catch (Exception e) {
            LOGGER.warn("写入旧数据迁移标记 {} 失败，下次启动会再次检查", marker, e);
         }
      }

      return new MigrationOutcome(target);
   }

   private record MigrationOutcome(Path path) {
   }
}
