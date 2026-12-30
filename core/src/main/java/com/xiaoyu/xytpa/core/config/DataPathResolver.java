package com.xiaoyu.xytpa.core.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/** 数据路径解析：配置留空用默认路径，非法或指向保留文件时告警并回退到默认路径。 */
public final class DataPathResolver {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");

   private DataPathResolver() {
   }

   public static Path resolve(String configured, Path fallback, Path worldData, String fileName,
                              Path configDir, Path configPath) {
      if (configured == null || configured.isBlank()) {
         return fallback;
      }
      Path resolved = DataPaths.resolve(worldData, configured, fileName, configDir);
      if (resolved == null) {
         LOGGER.warn("配置的数据路径不合法或不在允许目录内，改用默认路径: {}", configured);
         return fallback;
      }
      if (DataPaths.isReserved(worldData, resolved, configPath, configDir)) {
         LOGGER.warn("配置的数据路径指向保留文件，改用默认路径: {}", configured);
         return fallback;
      }
      return resolved;
   }
}
