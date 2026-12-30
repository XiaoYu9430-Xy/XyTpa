package com.xiaoyu.xytpa.core.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 家/地标数据文件的路径策略：只允许落在 {@code <world>/tpamod} 或 {@code config/tpamod} 目录下，
 * 且不能指向固定数据文件、配置文件或服务器关键文件。
 */
public final class DataPaths {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");

   private static final List<String> CONFIG_DIR_FILES = List.of(
      "tpa_config.json", "homes.json", "landmarks.json", "death_points.json", "pre_teleports.json",
      "request_preferences.json");
   private static final List<String> FIXED_WORLD_FILES = List.of(
      "death_points.json", "pre_teleports.json", "request_preferences.json");
   private static final Set<String> PROTECTED_SERVER_FILES = Set.of(
      "ops.json", "whitelist.json", "banned-players.json", "banned-ips.json", "server.properties",
      "usercache.json", "permissions.json", "eula.txt", "level.dat", "level.dat_old", "session.lock");

   private DataPaths() {
   }

   /**
    * 解析配置的数据路径。空白配置返回默认文件（{@code <world>/tpamod/<fileName>}）；
    * 非空配置必须是白名单目录内的合法路径，否则返回 {@code null}。
    */
   public static Path resolve(Path worldDataDir, String configured, String fileName, Path configDir) {
      if (worldDataDir == null) {
         return null;
      }
      Path worldRoot = worldDataDir.toAbsolutePath().normalize();
      if (configured == null || configured.isBlank()) {
         return worldRoot.resolve(fileName);
      }
      Path candidate;
      try {
         candidate = Path.of(configured).toAbsolutePath().normalize();
      } catch (InvalidPathException e) {
         LOGGER.warn("配置的数据路径无效: {}", configured, e);
         return null;
      }
      return isAllowed(worldRoot, candidate, configDir) ? candidate : null;
   }

   /** 数据文件只能位于 {@code <world>/tpamod} 或 {@code config/tpamod} 目录内（解析符号链接后再校验）。 */
   private static boolean isAllowed(Path worldDataDir, Path candidate, Path configDir) {
      if (worldDataDir == null || candidate == null) {
         return false;
      }
      Path normalized = candidate.toAbsolutePath().normalize();
      Path worldRoot = worldDataDir.toAbsolutePath().normalize();
      Path configRoot = configDir == null ? null : configDir.toAbsolutePath().normalize();
      if (normalized.equals(worldRoot) || normalized.equals(configRoot)) {
         return false;
      }
      return withinRoot(normalized, worldRoot) || (configRoot != null && withinRoot(normalized, configRoot));
   }

   /** 家/地标数据文件不能与固定数据文件、配置文件或服务器关键文件重名。 */
   public static boolean isReserved(Path worldDataDir, Path candidate, Path configPath, Path configDir) {
      if (worldDataDir == null || candidate == null) {
         return true;
      }
      Path normalized = candidate.toAbsolutePath().normalize();
      if (configPath != null && normalized.equals(configPath.toAbsolutePath().normalize())) {
         return true;
      }
      Path fileName = normalized.getFileName();
      String name = fileName == null ? "" : fileName.toString().toLowerCase(Locale.ROOT);
      if (PROTECTED_SERVER_FILES.contains(name)) {
         return true;
      }
      if (configDir != null) {
         Path configRoot = configDir.toAbsolutePath().normalize();
         for (String file : CONFIG_DIR_FILES) {
            if (normalized.equals(configRoot.resolve(file).normalize())) {
               return true;
            }
         }
      }
      Path worldRoot = worldDataDir.toAbsolutePath().normalize();
      for (String file : FIXED_WORLD_FILES) {
         if (normalized.equals(worldRoot.resolve(file).normalize())) {
            return true;
         }
      }
      return false;
   }

   private static boolean withinRoot(Path candidate, Path root) {
      if (!candidate.startsWith(root)) {
         return false;
      }
      try {
         Path realRoot = Files.exists(root) ? root.toRealPath() : root;
         Path realCandidate = realPathOfNearestExisting(candidate);
         return realCandidate.startsWith(realRoot);
      } catch (IOException e) {
         return false;
      }
   }

   /** 目标文件可能还不存在：取最近的已存在父目录的真实路径，再拼上剩余文件名。 */
   private static Path realPathOfNearestExisting(Path path) throws IOException {
      Path existing = path;
      Path remainder = null;
      while (existing != null && !Files.exists(existing)) {
         Path name = existing.getFileName();
         if (name == null) {
            break;
         }
         remainder = remainder == null ? name : name.resolve(remainder);
         existing = existing.getParent();
      }
      if (existing == null) {
         return path;
      }
      Path real = existing.toRealPath();
      return remainder == null ? real : real.resolve(remainder).normalize();
   }
}
