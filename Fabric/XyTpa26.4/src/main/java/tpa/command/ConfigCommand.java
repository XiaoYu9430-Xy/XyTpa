package tpa.command;

import net.minecraft.server.permissions.Permission.HasCommandLevel;
import net.minecraft.server.permissions.PermissionLevel;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import tpa.api.HomeService;
import tpa.api.LandmarkService;
import tpa.api.ReloadPlan;
import tpa.chat.ChatComponents;
import tpa.chat.Messages;
import tpa.chat.Translations;
import tpa.config.ConfigLoader;
import tpa.config.TpaConfig;
import tpa.data.storage.AsyncSaver;
import tpa.TpaServices;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * {@code /xytpa config <key> <value>}：OP4 在游戏内修改配置项并自动重新载入；
 * 重新载入失败时不修改配置文件。
 */
public class ConfigCommand {
   private static final String EMPTY_PREFIX = "\"\"";
   private static final List<String> CONFIG_DIR_FILES = List.of(
      "tpa_config.json", "homes.json", "landmarks.json", "death_points.json", "pre_teleports.json",
      "request_preferences.json");
   private static final List<String> FIXED_WORLD_FILES = List.of(
      "death_points.json", "pre_teleports.json", "request_preferences.json");
   private static final Set<String> PROTECTED_SERVER_FILES = Set.of(
      "ops.json", "whitelist.json", "banned-players.json", "banned-ips.json", "server.properties",
      "usercache.json", "permissions.json", "eula.txt", "level.dat", "level.dat_old", "session.lock");
   private static final List<String> KEYS = List.of(
      "maxHomesPerPlayer",
      "allowCrossWorld",
      "maxLandmarks",
      "landmarksDataPath",
      "homesDataPath",
      "requestTimeoutSeconds",
      "maxPendingRequestsPerRequester",
      "maxPendingRequestsPerTarget",
      "requestCooldownSeconds",
      "teleportWarmupSeconds",
      "teleportCooldownSeconds",
      "blockTeleportInCombat",
      "tpaEnabled",
      "homeEnabled",
      "landmarkEnabled",
      "backEnabled",
      "backdeathEnabled",
      "disabledDimensions",
      "chatPrefix"
   );

   private final ConfigLoader configLoader;
   private final HomeService homeService;
   private final LandmarkService landmarkService;

   public ConfigCommand(ConfigLoader configLoader, HomeService homeService, LandmarkService landmarkService) {
      this.configLoader = configLoader;
      this.homeService = homeService;
      this.landmarkService = landmarkService;
   }

   /** {@code /xytpa config <key> <value>} */
   public LiteralArgumentBuilder<CommandSourceStack> configSubcommand() {
      return Commands.literal("config")
         .requires(source -> source.permissions().hasPermission(new HasCommandLevel(PermissionLevel.OWNERS)))
         .executes(context -> showHelp(context.getSource()))
         .then(new SilentLiteralNode(Commands.literal("help")
            .executes(context -> showHelp(context.getSource())).build()))
         .then(Commands.argument(CommandArgs.KEY, StringArgumentType.word())
            .then(Commands.argument(CommandArgs.VALUE, StringArgumentType.greedyString())
               .executes(this::runConfig)));
   }

   private static boolean isNumericKey(String key) {
      return switch (key) {
         case "maxHomesPerPlayer", "maxLandmarks", "requestTimeoutSeconds",
            "maxPendingRequestsPerRequester", "maxPendingRequestsPerTarget",
            "requestCooldownSeconds", "teleportWarmupSeconds", "teleportCooldownSeconds" -> true;
         default -> false;
      };
   }

   private static boolean isBooleanKey(String key) {
      return switch (key) {
         case "allowCrossWorld", "blockTeleportInCombat", "tpaEnabled", "homeEnabled",
            "landmarkEnabled", "backEnabled", "backdeathEnabled" -> true;
         default -> false;
      };
   }

   private static String usageKey(String key) {
      if (isNumericKey(key)) {
         return "tpamod.help.usage.config_number";
      }
      if (isBooleanKey(key)) {
         return "tpamod.help.usage.config_boolean";
      }
      return "tpamod.help.usage.config_key";
   }

   /** {@code /xytpa config}：列出 OP4 可修改的配置项与当前值；控制台输出英文纯文本。 */
   private int showHelp(CommandSourceStack source) {
      ServerPlayer player = source.getPlayer();
      TpaConfig config = this.configLoader.current();
      if (player == null) {
         for (String key : KEYS) {
            String line = Translations.tr(null, usageKey(key), key)
               + " - " + Translations.tr(null, "tpamod.help.hover.config." + key)
               + " (" + Translations.tr(null, "tpamod.help.config_current", displayValue(config, key)) + ")";
            source.sendSuccess(() -> Component.literal(line), false);
         }
         return 1;
      }

      Messages.send(player, ChatComponents.helpHeader(player, "tpamod.help.group_config"));
      int index = 1;
      for (String key : KEYS) {
         String label = Translations.tr(player, usageKey(key), key);
         String hover = Translations.tr(player, "tpamod.help.hover.config." + key) + "\n"
            + Translations.tr(player, "tpamod.help.config_current", displayValue(config, key));
         Messages.send(player, ChatComponents.helpEntryWithHover(player, index++, label,
            "/xytpa config " + key + " ", hover));
      }
      Messages.send(player, ChatComponents.gray(Messages.tr(player, "tpamod.help.hint")));
      return 1;
   }

   private int runConfig(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = context.getSource();
      String inputKey = StringArgumentType.getString(context, CommandArgs.KEY);
      String value = StringArgumentType.getString(context, CommandArgs.VALUE);
      String key = canonicalKey(inputKey);

      if (key == null) {
         Messages.feedback(source, "tpamod.command.config_unknown_key",
            "Unknown config key: %s", inputKey);
         return 0;
      }

      TpaConfig oldConfig = this.configLoader.current();
      String originalText = this.configLoader.readRawText();
      ConfigLoader.PreparedReload prepared = originalText == null
         ? null : this.configLoader.prepareFromText(originalText);
      if (originalText == null || prepared == null) {
         Messages.feedback(source, "tpamod.command.config_unavailable",
            "Config file cannot be read; nothing was changed");
         return 0;
      }

      TpaConfig edited = prepared.config();
      String expected = applyValue(edited, key, value, source);
      if (expected != null) {
         Messages.feedback(source, "tpamod.command.config_invalid_value",
            "Invalid value for %s: %s (expected: %s)", key, value, expected);
         return 0;
      }

      Path worldData = worldDataPath(source);
      boolean homesChanged = !Objects.equals(
         resolveDataPath(oldConfig.homesDataPath, worldData, "homes.json"),
         resolveDataPath(edited.homesDataPath, worldData, "homes.json"));
      boolean landmarksChanged = !Objects.equals(
         resolveDataPath(oldConfig.landmarksDataPath, worldData, "landmarks.json"),
         resolveDataPath(edited.landmarksDataPath, worldData, "landmarks.json"));

      ServerPlayer player = source.getPlayer();
      ReloadPlan homes = null;
      ReloadPlan landmarks = null;
      String failure = null;
      AsyncSaver.beginBudget(10_000L);
      try {
         if (homesChanged) {
            homes = this.homeService.prepareReload(edited.homesDataPath);
            if (!homes.success()) {
               failure = ReloadSupport.describeFailure(player, "tpamod.command.component.homes", homes.result());
            }
         }
         if (landmarksChanged) {
            landmarks = this.landmarkService.prepareReload(edited.landmarksDataPath);
            if (!landmarks.success()) {
               String reason = ReloadSupport.describeFailure(player,
                  "tpamod.command.component.landmarks", landmarks.result());
               failure = failure == null ? reason : failure + ", " + reason;
            }
         }
      } finally {
         AsyncSaver.clearBudget();
      }

      if (failure != null) {
         Messages.feedback(source, "tpamod.command.config_reload_failed",
            "Reload failed; nothing was changed: %s", failure);
         return 0;
      }

      if (!this.configLoader.writeEdited(originalText, edited)) {
         Messages.feedback(source, "tpamod.command.config_write_failed",
            "Failed to write the config file; nothing was changed");
         return 0;
      }
      this.configLoader.commitEdited(prepared);
      if (homes != null) {
         homes.commit();
      }
      if (landmarks != null) {
         landmarks.commit();
      }
      Messages.setPrefix(edited.chatPrefix);
      Messages.feedback(source, "tpamod.command.config_success",
         "Updated %s = %s and reloaded the configuration", key, displayValue(edited, key));
      return 1;
   }

   private static String canonicalKey(String input) {
      for (String key : KEYS) {
         if (key.equalsIgnoreCase(input)) {
            return key;
         }
      }
      return null;
   }

   public static String displayValue(TpaConfig config, String key) {
      return switch (key) {
         case "maxHomesPerPlayer" -> Integer.toString(config.maxHomesPerPlayer);
         case "allowCrossWorld" -> Boolean.toString(config.allowCrossWorld);
         case "maxLandmarks" -> Integer.toString(config.maxLandmarks);
         case "landmarksDataPath" -> config.landmarksDataPath.isBlank() ? "default" : config.landmarksDataPath;
         case "homesDataPath" -> config.homesDataPath.isBlank() ? "default" : config.homesDataPath;
         case "requestTimeoutSeconds" -> Integer.toString(config.requestTimeoutSeconds);
         case "maxPendingRequestsPerRequester" -> Integer.toString(config.maxPendingRequestsPerRequester);
         case "maxPendingRequestsPerTarget" -> Integer.toString(config.maxPendingRequestsPerTarget);
         case "requestCooldownSeconds" -> Integer.toString(config.requestCooldownSeconds);
         case "teleportWarmupSeconds" -> Integer.toString(config.teleportWarmupSeconds);
         case "teleportCooldownSeconds" -> Integer.toString(config.teleportCooldownSeconds);
         case "blockTeleportInCombat" -> Boolean.toString(config.blockTeleportInCombat);
         case "tpaEnabled" -> Boolean.toString(config.tpaEnabled);
         case "homeEnabled" -> Boolean.toString(config.homeEnabled);
         case "landmarkEnabled" -> Boolean.toString(config.landmarkEnabled);
         case "backEnabled" -> Boolean.toString(config.backEnabled);
         case "backdeathEnabled" -> Boolean.toString(config.backdeathEnabled);
         case "disabledDimensions" -> config.disabledDimensions.isEmpty()
            ? "none" : String.join(",", config.disabledDimensions);
         case "chatPrefix" -> config.chatPrefix.isEmpty() ? EMPTY_PREFIX : config.chatPrefix;
         default -> key;
      };
   }

   private static Path worldDataPath(CommandSourceStack source) {
      return source.getServer().getWorldPath(LevelResource.ROOT)
         .toAbsolutePath().normalize().resolve("tpamod");
   }

   private static Path resolveDataPath(String configured, Path worldData, String fileName) {
      if (configured == null || configured.isBlank()) {
         return worldData.resolve(fileName);
      }
      try {
         return Path.of(configured).toAbsolutePath().normalize();
      } catch (InvalidPathException e) {
         return null;
      }
   }

   /** 把值写入配置对象；成功返回 null，值非法时返回期望格式说明。 */
   private String applyValue(TpaConfig config, String key, String value, CommandSourceStack source) {
      switch (key) {
         case "maxHomesPerPlayer" -> {
            Integer parsed = parseInt(value, ConfigLoader.MIN_COUNT, ConfigLoader.MAX_HOMES);
            if (parsed == null) {
               return ConfigLoader.MIN_COUNT + "-" + ConfigLoader.MAX_HOMES;
            }
            config.maxHomesPerPlayer = parsed;
         }
         case "allowCrossWorld" -> {
            Boolean parsed = parseBoolean(value);
            if (parsed == null) {
               return "true|false";
            }
            config.allowCrossWorld = parsed;
         }
         case "maxLandmarks" -> {
            Integer parsed = parseInt(value, ConfigLoader.MIN_COUNT, ConfigLoader.MAX_LANDMARKS);
            if (parsed == null) {
               return ConfigLoader.MIN_COUNT + "-" + ConfigLoader.MAX_LANDMARKS;
            }
            config.maxLandmarks = parsed;
         }
         case "landmarksDataPath" -> {
            String error = applyDataPath(config, false, value, source);
            if (error != null) {
               return error;
            }
         }
         case "homesDataPath" -> {
            String error = applyDataPath(config, true, value, source);
            if (error != null) {
               return error;
            }
         }
         case "requestTimeoutSeconds" -> {
            Integer parsed = parseInt(value, ConfigLoader.MIN_REQUEST_TIMEOUT, ConfigLoader.MAX_REQUEST_TIMEOUT);
            if (parsed == null) {
               return ConfigLoader.MIN_REQUEST_TIMEOUT + "-" + ConfigLoader.MAX_REQUEST_TIMEOUT;
            }
            config.requestTimeoutSeconds = parsed;
         }
         case "maxPendingRequestsPerRequester" -> {
            Integer parsed = parseInt(value, ConfigLoader.MIN_COUNT, ConfigLoader.MAX_REQUEST_COUNT);
            if (parsed == null) {
               return ConfigLoader.MIN_COUNT + "-" + ConfigLoader.MAX_REQUEST_COUNT;
            }
            config.maxPendingRequestsPerRequester = parsed;
         }
         case "maxPendingRequestsPerTarget" -> {
            Integer parsed = parseInt(value, ConfigLoader.MIN_COUNT, ConfigLoader.MAX_REQUEST_COUNT);
            if (parsed == null) {
               return ConfigLoader.MIN_COUNT + "-" + ConfigLoader.MAX_REQUEST_COUNT;
            }
            config.maxPendingRequestsPerTarget = parsed;
         }
         case "requestCooldownSeconds" -> {
            Integer parsed = parseInt(value, 0, ConfigLoader.MAX_SECONDS);
            if (parsed == null) {
               return "0-" + ConfigLoader.MAX_SECONDS;
            }
            config.requestCooldownSeconds = parsed;
         }
         case "teleportWarmupSeconds" -> {
            Integer parsed = parseInt(value, 0, ConfigLoader.MAX_WARMUP);
            if (parsed == null) {
               return "0-" + ConfigLoader.MAX_WARMUP;
            }
            config.teleportWarmupSeconds = parsed;
         }
         case "teleportCooldownSeconds" -> {
            Integer parsed = parseInt(value, 0, ConfigLoader.MAX_SECONDS);
            if (parsed == null) {
               return "0-" + ConfigLoader.MAX_SECONDS;
            }
            config.teleportCooldownSeconds = parsed;
         }
         case "blockTeleportInCombat" -> {
            Boolean parsed = parseBoolean(value);
            if (parsed == null) {
               return "true|false";
            }
            config.blockTeleportInCombat = parsed;
         }
         case "tpaEnabled" -> {
            Boolean parsed = parseBoolean(value);
            if (parsed == null) {
               return "true|false";
            }
            config.tpaEnabled = parsed;
         }
         case "homeEnabled" -> {
            Boolean parsed = parseBoolean(value);
            if (parsed == null) {
               return "true|false";
            }
            config.homeEnabled = parsed;
         }
         case "landmarkEnabled" -> {
            Boolean parsed = parseBoolean(value);
            if (parsed == null) {
               return "true|false";
            }
            config.landmarkEnabled = parsed;
         }
         case "backEnabled" -> {
            Boolean parsed = parseBoolean(value);
            if (parsed == null) {
               return "true|false";
            }
            config.backEnabled = parsed;
         }
         case "backdeathEnabled" -> {
            Boolean parsed = parseBoolean(value);
            if (parsed == null) {
               return "true|false";
            }
            config.backdeathEnabled = parsed;
         }
         case "disabledDimensions" -> {
            List<String> dimensions = parseDimensions(value);
            Set<String> known = new TreeSet<>();
            for (ResourceKey<Level> level : source.getServer().levelKeys()) {
               known.add(level.identifier().toString());
            }
            if (dimensions == null || !known.containsAll(dimensions)) {
               return "none | " + String.join(",", known);
            }
            config.disabledDimensions = dimensions;
         }
         case "chatPrefix" -> {
            String prefix = EMPTY_PREFIX.equals(value) ? "" : value;
            prefix = prefix.trim();
            if (prefix.length() > ConfigLoader.MAX_PREFIX_LENGTH) {
               return "0-" + ConfigLoader.MAX_PREFIX_LENGTH + " chars";
            }
            config.chatPrefix = prefix;
         }
         default -> {
            return "unknown";
         }
      }
      return null;
   }

   private String applyDataPath(TpaConfig config, boolean homes, String value, CommandSourceStack source) {
      String path = parsePath(value);
      Path worldData = worldDataPath(source);
      Path candidate = resolveDataPath(path, worldData, homes ? "homes.json" : "landmarks.json");
      if (candidate == null) {
         return "default | valid path";
      }
      if (candidate.equals(this.configLoader.path())) {
         return "default | path (reserved file)";
      }
      Path other = resolveDataPath(homes ? config.landmarksDataPath : config.homesDataPath,
         worldData, homes ? "landmarks.json" : "homes.json");
      if (other == null) {
         other = worldData.resolve(homes ? "landmarks.json" : "homes.json");
      }
      if (candidate.equals(other)) {
         return "default | path (same file as the other data file)";
      }
      if (isReservedDataPath(candidate, worldData)) {
         return "default | path (reserved data file)";
      }
      if (homes) {
         config.homesDataPath = path;
      } else {
         config.landmarksDataPath = path;
      }
      return null;
   }

   /** 固定数据文件与服务器关键文件不允许被配置为家/地标数据路径。 */
   private static boolean isReservedDataPath(Path candidate, Path worldData) {
      String name = candidate.getFileName() == null ? "" : candidate.getFileName().toString().toLowerCase(Locale.ROOT);
      if (PROTECTED_SERVER_FILES.contains(name)) {
         return true;
      }
      Path configDir = TpaServices.CONFIG_DIR.toAbsolutePath().normalize();
      for (String file : CONFIG_DIR_FILES) {
         if (candidate.equals(configDir.resolve(file).normalize())) {
            return true;
         }
      }
      for (String file : FIXED_WORLD_FILES) {
         if (candidate.equals(worldData.resolve(file).normalize())) {
            return true;
         }
      }
      return false;
   }

   private static Integer parseInt(String value, int min, int max) {
      try {
         int parsed = Integer.parseInt(value.trim());
         return parsed >= min && parsed <= max ? parsed : null;
      } catch (NumberFormatException e) {
         return null;
      }
   }

   private static Boolean parseBoolean(String value) {
      String normalized = value.trim().toLowerCase(Locale.ROOT);
      if ("true".equals(normalized)) {
         return Boolean.TRUE;
      }
      if ("false".equals(normalized)) {
         return Boolean.FALSE;
      }
      return null;
   }

   private static String parsePath(String value) {
      return "default".equalsIgnoreCase(value.trim()) ? "" : value.trim();
   }

   private static List<String> parseDimensions(String value) {
      if ("none".equalsIgnoreCase(value.trim())) {
         return new ArrayList<>();
      }
      List<String> dimensions = new ArrayList<>();
      for (String part : value.split(",")) {
         String id = part.trim().toLowerCase(Locale.ROOT);
         if (!id.isEmpty()) {
            dimensions.add(id);
         }
      }
      return dimensions;
   }
}
