package tpa.command;

import com.xiaoyu.xytpa.core.command.CommandArgs;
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
import com.xiaoyu.xytpa.core.api.HomeService;
import com.xiaoyu.xytpa.core.api.LandmarkService;
import com.xiaoyu.xytpa.core.api.ReloadPlan;
import tpa.chat.ChatComponents;
import tpa.chat.Messages;
import tpa.chat.Translations;
import com.xiaoyu.xytpa.core.config.ConfigLoader;
import com.xiaoyu.xytpa.core.config.DataPaths;
import com.xiaoyu.xytpa.core.config.TpaConfig;
import com.xiaoyu.xytpa.core.data.storage.AsyncSaver;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * {@code /xytpa config <key> <value>}：OP4 在游戏内修改配置项并自动重新载入；
 * 重新载入失败时不修改配置文件。
 */
public class ConfigCommand {
   private static final String EMPTY_PREFIX = "\"\"";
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
         .requires(CommandSupport.REQUIRES_OWNERS)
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
      Messages.send(player, ChatComponents.gray(Translations.tr(player, "tpamod.help.hint")));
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
         DataPaths.resolve(worldData, oldConfig.homesDataPath, "homes.json", this.configLoader.configDir()),
         DataPaths.resolve(worldData, edited.homesDataPath, "homes.json", this.configLoader.configDir()));
      boolean landmarksChanged = !Objects.equals(
         DataPaths.resolve(worldData, oldConfig.landmarksDataPath, "landmarks.json", this.configLoader.configDir()),
         DataPaths.resolve(worldData, edited.landmarksDataPath, "landmarks.json", this.configLoader.configDir()));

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

   /** 把值写入配置对象；成功返回 null，值非法时返回期望格式说明。 */
   private String applyValue(TpaConfig config, String key, String value, CommandSourceStack source) {
      switch (key) {
         case "maxHomesPerPlayer" -> {
            return applyInt(value, ConfigLoader.MIN_COUNT, ConfigLoader.MAX_HOMES,
               parsed -> config.maxHomesPerPlayer = parsed);
         }
         case "allowCrossWorld" -> {
            return applyBool(value, parsed -> config.allowCrossWorld = parsed);
         }
         case "maxLandmarks" -> {
            return applyInt(value, ConfigLoader.MIN_COUNT, ConfigLoader.MAX_LANDMARKS,
               parsed -> config.maxLandmarks = parsed);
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
            return applyInt(value, ConfigLoader.MIN_REQUEST_TIMEOUT, ConfigLoader.MAX_REQUEST_TIMEOUT,
               parsed -> config.requestTimeoutSeconds = parsed);
         }
         case "maxPendingRequestsPerRequester" -> {
            return applyInt(value, ConfigLoader.MIN_COUNT, ConfigLoader.MAX_REQUEST_COUNT,
               parsed -> config.maxPendingRequestsPerRequester = parsed);
         }
         case "maxPendingRequestsPerTarget" -> {
            return applyInt(value, ConfigLoader.MIN_COUNT, ConfigLoader.MAX_REQUEST_COUNT,
               parsed -> config.maxPendingRequestsPerTarget = parsed);
         }
         case "requestCooldownSeconds" -> {
            return applyInt(value, 0, ConfigLoader.MAX_SECONDS, parsed -> config.requestCooldownSeconds = parsed);
         }
         case "teleportWarmupSeconds" -> {
            return applyInt(value, 0, ConfigLoader.MAX_WARMUP, parsed -> config.teleportWarmupSeconds = parsed);
         }
         case "teleportCooldownSeconds" -> {
            return applyInt(value, 0, ConfigLoader.MAX_SECONDS, parsed -> config.teleportCooldownSeconds = parsed);
         }
         case "blockTeleportInCombat" -> {
            return applyBool(value, parsed -> config.blockTeleportInCombat = parsed);
         }
         case "tpaEnabled" -> {
            return applyBool(value, parsed -> config.tpaEnabled = parsed);
         }
         case "homeEnabled" -> {
            return applyBool(value, parsed -> config.homeEnabled = parsed);
         }
         case "landmarkEnabled" -> {
            return applyBool(value, parsed -> config.landmarkEnabled = parsed);
         }
         case "backEnabled" -> {
            return applyBool(value, parsed -> config.backEnabled = parsed);
         }
         case "backdeathEnabled" -> {
            return applyBool(value, parsed -> config.backdeathEnabled = parsed);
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

   /** 配置目录（配置文件所在目录），用于数据路径白名单校验。 */
   private String applyDataPath(TpaConfig config, boolean homes, String value, CommandSourceStack source) {
      String path = parsePath(value);
      Path worldData = worldDataPath(source);
      String fileName = homes ? "homes.json" : "landmarks.json";
      Path candidate;
      if (path.isEmpty()) {
         candidate = worldData.resolve(fileName);
      } else {
         candidate = DataPaths.resolve(worldData, path, fileName, this.configLoader.configDir());
         if (candidate == null) {
            return "default | path under <world>/tpamod or config/tpamod";
         }
      }
      if (candidate.equals(this.configLoader.path())) {
         return "default | path (reserved file)";
      }
      Path other = DataPaths.resolve(worldData, homes ? config.landmarksDataPath : config.homesDataPath,
         homes ? "landmarks.json" : "homes.json", this.configLoader.configDir());
      if (other == null) {
         other = worldData.resolve(homes ? "landmarks.json" : "homes.json");
      }
      if (candidate.equals(other)) {
         return "default | path (same file as the other data file)";
      }
      if (DataPaths.isReserved(worldData, candidate, this.configLoader.path(), this.configLoader.configDir())) {
         return "default | path (reserved data file)";
      }
      if (homes) {
         config.homesDataPath = path;
      } else {
         config.landmarksDataPath = path;
      }
      return null;
   }

   /** 解析整数并写入 setter；非法时返回 min-max 提示。 */
   private static String applyInt(String value, int min, int max, IntConsumer setter) {
      Integer parsed = parseInt(value, min, max);
      if (parsed == null) {
         return min + "-" + max;
      }
      setter.accept(parsed);
      return null;
   }

   /** 解析布尔值并写入 setter；非法时返回 true|false 提示。 */
   private static String applyBool(String value, Consumer<Boolean> setter) {
      Boolean parsed = parseBoolean(value);
      if (parsed == null) {
         return "true|false";
      }
      setter.accept(parsed);
      return null;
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
