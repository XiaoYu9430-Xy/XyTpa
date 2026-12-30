package com.xiaoyu.xytpa.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.xiaoyu.xytpa.core.data.storage.JsonStorage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.List;
import java.util.Locale;

public final class ConfigLoader {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");
   public static final int MIN_COUNT = 1;
   public static final int MAX_HOMES = 1000;
   public static final int MAX_LANDMARKS = 10000;
   public static final int MAX_REQUEST_COUNT = 100;
   public static final int MIN_REQUEST_TIMEOUT = 5;
   public static final int MAX_REQUEST_TIMEOUT = 3600;
   public static final int MAX_SECONDS = 3600;
   public static final int MAX_WARMUP = 10;
   public static final int MAX_PREFIX_LENGTH = 64;
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

   private final Path configPath;
   private TpaConfig config = new TpaConfig();
   private boolean configLoaded;

   public ConfigLoader(Path configPath) {
      this.configPath = configPath.toAbsolutePath().normalize();
   }

   public Path path() {
      return this.configPath;
   }

   /** 配置文件所在目录；没有父目录时退回配置文件路径本身。 */
   public Path configDir() {
      Path path = path();
      Path parent = path.getParent();
      return parent != null ? parent : path;
   }

   /**
    * 读取并解析配置文件，但不修改当前内存配置。
    *
    * @return 可提交的新配置；读取或解析失败时返回 null，并保持当前内存配置不变
    */
   public PreparedReload prepareReload() {
      return this.prepareReload(false);
   }

   /**
    * @param createIfMissing 初始加载时允许用默认配置创建缺失的配置文件；运行期重载不允许
    */
   private PreparedReload prepareReload(boolean createIfMissing) {
      String json;
      try {
         json = JsonStorage.readString(this.configPath);
      } catch (IOException e) {
         LOGGER.error("读取配置文件 {} 失败，保留原配置", this.configPath, e);
         return null;
      }

      if (json == null) {
         if (!createIfMissing) {
            LOGGER.error("配置文件 {} 不存在，无法重新加载，保留原配置", this.configPath);
            return null;
         }
         return new PreparedReload(new TpaConfig(), true);
      } else if (json.isBlank()) {
         LOGGER.error("配置文件 {} 为空，保留原文件，请手动修复", this.configPath);
         JsonStorage.backupCorrupt(this.configPath);
         return null;
      } else {
         TpaConfig loaded;
         try {
            loaded = GSON.fromJson(json, TpaConfig.class);
            if (loaded == null) {
               LOGGER.error("配置文件 {} 不是预期的 JSON 对象，保留原文件，请手动修复", this.configPath);
               JsonStorage.backupCorrupt(this.configPath);
               return null;
            }
         } catch (Exception e) {
            LOGGER.error("解析配置文件 {} 失败，保留原文件，请手动修复", this.configPath, e);
            JsonStorage.backupCorrupt(this.configPath);
            return null;
         }

         boolean needSave = normalize(loaded);
         return new PreparedReload(loaded, needSave);
      }
   }

   private static boolean normalize(TpaConfig loaded) {
      boolean needSave = applyBounds(loaded);

      if (isLegacyDefaultPath(loaded.homesDataPath, "homes.json")) {
         loaded.homesDataPath = "";
         needSave = true;
      }

      if (isLegacyDefaultPath(loaded.landmarksDataPath, "landmarks.json")) {
         loaded.landmarksDataPath = "";
         needSave = true;
      }

      return needSave;
   }

   /**
    * 提交由 {@link #prepareReload()} 准备好的配置。需要规范化时先写入磁盘，
    * 写入失败则完整保留旧内存配置，避免内存与磁盘不一致。
    */
   public boolean commitReload(PreparedReload prepared) {
      if (prepared == null) {
         return false;
      }
      if (prepared.needSave && !JsonStorage.writeAtomic(this.configPath, GSON.toJson(prepared.config))) {
         LOGGER.error("写入规范化后的配置 {} 失败，保留旧内存配置", this.configPath);
         return false;
      }

      this.config = prepared.config;
      this.configLoaded = true;
      return true;
   }

   public boolean load() {
      PreparedReload prepared = this.prepareReload(true);
      return prepared != null && this.commitReload(prepared);
   }

   /** 当前内存配置是否来自一次成功的读取/提交。 */
   public boolean isConfigLoaded() {
      return this.configLoaded;
   }

   public TpaConfig current() {
      return this.config;
   }

   /** 解析给定配置原文并规范化，供命令单次读取后修改使用；失败返回 null。 */
   public PreparedReload prepareFromText(String json) {
      if (json == null || json.isBlank()) {
         return null;
      }
      try {
         TpaConfig loaded = GSON.fromJson(json, TpaConfig.class);
         if (loaded == null) {
            return null;
         }
         boolean needSave = normalize(loaded);
         return new PreparedReload(loaded, needSave);
      } catch (Exception e) {
         LOGGER.error("解析配置文件原文失败", e);
         return null;
      }
   }

   /**
    * 将规范化后的配置写回磁盘，同时保留原文中不属于 TpaConfig 的字段。
    * 旧默认路径别名会按规范化规则写为默认值。失败时不改内存配置。
    */
   public boolean writeEdited(String rawText, TpaConfig edited) {
      JsonObject object;
      try {
         JsonElement root = JsonParser.parseString(rawText);
         if (!root.isJsonObject()) {
            LOGGER.error("配置文件 {} 的原文不是 JSON 对象，无法修改", this.configPath);
            return false;
         }
         object = root.getAsJsonObject();
      } catch (Exception e) {
         LOGGER.error("解析配置文件 {} 原文失败，无法修改", this.configPath, e);
         return false;
      }
      normalize(edited);
      JsonElement known = GSON.toJsonTree(edited);
      for (Map.Entry<String, JsonElement> entry : known.getAsJsonObject().entrySet()) {
         object.add(entry.getKey(), entry.getValue());
      }
      if (!JsonStorage.writeAtomic(this.configPath, GSON.toJson(object))) {
         LOGGER.error("写入修改后的配置 {} 失败，保留旧配置", this.configPath);
         return false;
      }
      return true;
   }

   /** 提交已经由 {@link #writeEdited(String, TpaConfig)} 写回磁盘的配置，不重写文件。 */
   public boolean commitEdited(PreparedReload prepared) {
      if (prepared == null) {
         return false;
      }
      this.config = prepared.config;
      this.configLoaded = true;
      return true;
   }

   /** 读取配置文件原文，供修改后写回；读取失败返回 null。 */
   public String readRawText() {
      try {
         return JsonStorage.readString(this.configPath);
      } catch (IOException e) {
         LOGGER.error("读取配置文件 {} 原文失败", this.configPath, e);
         return null;
      }
   }

   public static final class PreparedReload {
      private final TpaConfig config;
      private final boolean needSave;

      private PreparedReload(TpaConfig config, boolean needSave) {
         this.config = config;
         this.needSave = needSave;
      }

      public TpaConfig config() {
         return this.config;
      }
   }

   public boolean reload() {
      PreparedReload prepared = this.prepareReload(false);
      return prepared != null && this.commitReload(prepared);
   }

   private static boolean applyBounds(TpaConfig config) {
      boolean changed = false;
      int homes = clamp(config.maxHomesPerPlayer, MAX_HOMES, "maxHomesPerPlayer");
      if (homes != config.maxHomesPerPlayer) {
         config.maxHomesPerPlayer = homes;
         changed = true;
      }

      int landmarks = clamp(config.maxLandmarks, MAX_LANDMARKS, "maxLandmarks");
      if (landmarks != config.maxLandmarks) {
         config.maxLandmarks = landmarks;
         changed = true;
      }

      int timeout = clamp(config.requestTimeoutSeconds, MIN_REQUEST_TIMEOUT, MAX_REQUEST_TIMEOUT, "requestTimeoutSeconds");
      if (timeout != config.requestTimeoutSeconds) {
         config.requestTimeoutSeconds = timeout;
         changed = true;
      }
      int perRequester = clamp(config.maxPendingRequestsPerRequester, MAX_REQUEST_COUNT, "maxPendingRequestsPerRequester");
      if (perRequester != config.maxPendingRequestsPerRequester) {
         config.maxPendingRequestsPerRequester = perRequester;
         changed = true;
      }
      int perTarget = clamp(config.maxPendingRequestsPerTarget, MAX_REQUEST_COUNT, "maxPendingRequestsPerTarget");
      if (perTarget != config.maxPendingRequestsPerTarget) {
         config.maxPendingRequestsPerTarget = perTarget;
         changed = true;
      }
      int requestCooldown = clamp(config.requestCooldownSeconds, 0, MAX_SECONDS, "requestCooldownSeconds");
      if (requestCooldown != config.requestCooldownSeconds) {
         config.requestCooldownSeconds = requestCooldown;
         changed = true;
      }
      int warmup = clamp(config.teleportWarmupSeconds, 0, MAX_WARMUP, "teleportWarmupSeconds");
      if (warmup != config.teleportWarmupSeconds) {
         config.teleportWarmupSeconds = warmup;
         changed = true;
      }
      int teleportCooldown = clamp(config.teleportCooldownSeconds, 0, MAX_SECONDS, "teleportCooldownSeconds");
      if (teleportCooldown != config.teleportCooldownSeconds) {
         config.teleportCooldownSeconds = teleportCooldown;
         changed = true;
      }

      if (config.disabledDimensions == null) {
         config.disabledDimensions = new ArrayList<>();
         changed = true;
      } else {
         List<String> normalized = new ArrayList<>();
         for (String dimension : config.disabledDimensions) {
            if (dimension == null || dimension.isBlank()) {
               continue;
            }
            String id = dimension.trim().toLowerCase(Locale.ROOT);
            if (!normalized.contains(id)) {
               normalized.add(id);
            }
         }
         if (!normalized.equals(config.disabledDimensions)) {
            config.disabledDimensions = normalized;
            changed = true;
         }
      }

      if (config.chatPrefix == null) {
         config.chatPrefix = "[XyTpa]";
         changed = true;
      } else {
         String prefix = config.chatPrefix.trim();
         if (prefix.length() > MAX_PREFIX_LENGTH) {
            prefix = prefix.substring(0, MAX_PREFIX_LENGTH);
         }
         if (!prefix.equals(config.chatPrefix)) {
            config.chatPrefix = prefix;
            changed = true;
         }
      }

      return changed;
   }

   private static int clamp(int value, int max, String name) {
      return clamp(value, MIN_COUNT, max, name);
   }

   private static int clamp(int value, int min, int max, String name) {
      int clamped = Math.max(min, Math.min(value, max));
      if (clamped != value) {
         LOGGER.warn("配置项 {}={} 超出合理范围，已改为 {}", name, value, clamped);
      }

      return clamped;
   }

   private static boolean isLegacyDefaultPath(String configured, String fileName) {
      if (configured == null || configured.isBlank()) {
         return false;
      }

      String normalized = configured.replace('\\', '/');
      return normalized.equals("config/tpamod/" + fileName) || normalized.equals("./config/tpamod/" + fileName);
   }
}
