package com.xiaoyu.xytpa.core.data.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** 数据文件读写工具：先写临时文件再整体替换，坏文件备份为 .corrupt。 */
public final class JsonStorage {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");
   /** 单个数据文件读取上限，超过按读取失败处理，避免坏文件把主线程内存拖垮。 */
   private static final long MAX_READ_BYTES = 32L * 1024 * 1024;
   /** 每个数据文件最多保留的 .corrupt 备份份数。 */
   private static final int MAX_CORRUPT_BACKUPS = 10;

   private JsonStorage() {
   }

   public static boolean writeAtomic(Path path, String json) {
      Path tmp = null;
      try {
         Path target = path.toAbsolutePath();
         Path parent = target.getParent();
         if (parent != null) {
            Files.createDirectories(parent);
         }

         // 每次写入用独立临时文件，避免并发写入互相覆盖。
         Path fileName = target.getFileName();
         if (fileName == null) {
            LOGGER.error("写入 {} 失败：目标不是文件路径", path);
            return false;
         }
         String prefix = fileName.toString();
         if (prefix.length() < 3) {
            prefix = "tmp-" + prefix;
         }
         tmp = Files.createTempFile(parent, prefix + ".", ".tmp");
         Files.writeString(tmp, json, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
         try {
            if (Files.exists(target)) {
               Files.setPosixFilePermissions(tmp, Files.getPosixFilePermissions(target));
            } else {
               Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-r--r--"));
            }
         } catch (UnsupportedOperationException | IOException e) {
            LOGGER.warn("设置临时文件 {} 权限失败", tmp, e);
         }
         try {
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
         } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
         }
         return true;
      } catch (IOException | RuntimeException e) {
         LOGGER.error("写入 {} 失败", path, e);
         return false;
      } finally {
         if (tmp != null) {
            try {
               Files.deleteIfExists(tmp);
            } catch (IOException e) {
               LOGGER.warn("清理临时文件 {} 失败", tmp, e);
            }
         }
      }
   }

   public static Path backupCorrupt(Path path) {
      if (path == null) {
         return null;
      }

      try {
         Path backup = path.resolveSibling(path.getFileName() + "." + System.currentTimeMillis() + ".corrupt");
         Files.copy(path, backup, StandardCopyOption.REPLACE_EXISTING);
         LOGGER.warn("数据文件 {} 解析失败，已备份到 {}", path, backup);
         pruneCorruptBackups(path);
         return backup;
      } catch (NoSuchFileException e) {
         return null;
      } catch (IOException e) {
         LOGGER.error("备份损坏的数据文件 {} 失败", path, e);
         return null;
      }
   }

   /** 只保留最近 MAX_CORRUPT_BACKUPS 份备份，文件名里的毫秒时间戳可按字符串排序。 */
   private static void pruneCorruptBackups(Path source) {
      Path parent = source.toAbsolutePath().getParent();
      Path fileName = source.getFileName();
      if (parent == null || fileName == null) {
         return;
      }
      String prefix = fileName + ".";
      List<Path> backups = new ArrayList<>();
      try (Stream<Path> files = Files.list(parent)) {
         files.filter(Files::isRegularFile)
            .filter(candidate -> {
               String name = candidate.getFileName().toString();
               return name.startsWith(prefix) && name.endsWith(".corrupt");
            })
            .forEach(backups::add);
      } catch (IOException e) {
         LOGGER.warn("列出旧备份失败，跳过清理: {}", parent, e);
         return;
      }

      if (backups.size() <= MAX_CORRUPT_BACKUPS) {
         return;
      }
      backups.sort(Comparator.comparing(candidate -> candidate.getFileName().toString()));
      int toDelete = backups.size() - MAX_CORRUPT_BACKUPS;
      for (int i = 0; i < toDelete; i++) {
         Path oldest = backups.get(i);
         try {
            Files.deleteIfExists(oldest);
         } catch (IOException e) {
            LOGGER.warn("删除旧备份 {} 失败", oldest, e);
         }
      }
   }

   public static String readString(Path path) throws IOException {
      if (path == null) {
         return null;
      }

      try {
         long size = Files.size(path);
         if (size > MAX_READ_BYTES) {
            throw new IOException("数据文件 " + path + " 过大: " + size + " bytes（上限 " + MAX_READ_BYTES + "）");
         }
         return Files.readString(path, StandardCharsets.UTF_8);
      } catch (NoSuchFileException e) {
         return null;
      }
   }
}
