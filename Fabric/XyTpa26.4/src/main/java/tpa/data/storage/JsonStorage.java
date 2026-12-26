package tpa.data.storage;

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

/** 数据文件读写工具：先写临时文件再整体替换，坏文件备份为 .corrupt。 */
public final class JsonStorage {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");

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
         return backup;
      } catch (NoSuchFileException e) {
         return null;
      } catch (IOException e) {
         LOGGER.error("备份损坏的数据文件 {} 失败", path, e);
         return null;
      }
   }

   public static String readString(Path path) throws IOException {
      if (path == null) {
         return null;
      }

      try {
         return Files.readString(path, StandardCharsets.UTF_8);
      } catch (NoSuchFileException e) {
         return null;
      }
   }
}
