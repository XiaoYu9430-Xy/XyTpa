package com.xiaoyu.xytpa.core.config;

import com.xiaoyu.xytpa.core.data.storage.JsonStorage;
import com.xiaoyu.xytpa.core.data.storage.LoadFailure;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;

/** 旧全局数据文件向当前存档目录的一次性迁移，以及回退与失败描述。 */
public final class LegacyDataMigrator {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");
   private static final String MIGRATION_MARKER_PREFIX = ".legacy-data-migrated-";

   private final Path configDir;

   public LegacyDataMigrator(Path configDir) {
      this.configDir = configDir;
   }

   public Path legacyOrDefault(String fileName, Path worldData) {
      Path legacy = this.configDir.resolve(fileName);
      return Files.isRegularFile(legacy) ? legacy : worldData.resolve(fileName);
   }

   public static boolean isCustomPath(String configured) {
      return configured != null && !configured.isBlank();
   }

   public static String describeRelocationFailure(String label, Path path, LoadFailure failure) {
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
   public MigrationOutcome migrateLegacy(String fileName, Path worldData, boolean skipForCustomPath) {
      Path target = worldData.resolve(fileName);
      if (skipForCustomPath) {
         return new MigrationOutcome(target);
      }

      Path legacy = this.configDir.resolve(fileName);
      Path marker = this.configDir.resolve(MIGRATION_MARKER_PREFIX + fileName);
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

   public record MigrationOutcome(Path path) {
   }
}
