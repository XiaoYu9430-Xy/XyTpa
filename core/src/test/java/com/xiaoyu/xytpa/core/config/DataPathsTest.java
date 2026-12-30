package com.xiaoyu.xytpa.core.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataPathsTest {
   @TempDir
   Path temp;

   @Test
   void blankConfigFallsBackToDefaultFile() throws Exception {
      Path world = Files.createDirectories(this.temp.resolve("world/tpamod"));
      Path config = Files.createDirectories(this.temp.resolve("config/tpamod"));
      assertEquals(world.resolve("homes.json"), DataPaths.resolve(world, "  ", "homes.json", config));
   }

   @Test
   void customPathInsideWorldOrConfigIsAllowed() throws Exception {
      Path world = Files.createDirectories(this.temp.resolve("world/tpamod"));
      Path config = Files.createDirectories(this.temp.resolve("config/tpamod"));
      Path inWorld = world.resolve("player-homes.json");
      Path inConfig = config.resolve("player-homes.json");
      assertEquals(inWorld, DataPaths.resolve(world, inWorld.toString(), "homes.json", config));
      assertEquals(inConfig, DataPaths.resolve(world, inConfig.toString(), "homes.json", config));
   }

   @Test
   void pathOutsideAllowedDirsIsRejected() throws Exception {
      Path world = Files.createDirectories(this.temp.resolve("world/tpamod"));
      Path config = Files.createDirectories(this.temp.resolve("config/tpamod"));
      Path outside = this.temp.resolve("elsewhere/homes.json");
      assertNull(DataPaths.resolve(world, outside.toString(), "homes.json", config));
      assertNull(DataPaths.resolve(world, world.toString(), "homes.json", config));
      assertNull(DataPaths.resolve(world, config.toString(), "homes.json", config));
      assertNull(DataPaths.resolve(world, config.resolve("homes.json").toString(), "homes.json", null));
   }

   @Test
   void reservedFilesAreDetected() throws Exception {
      Path world = Files.createDirectories(this.temp.resolve("world/tpamod"));
      Path config = Files.createDirectories(this.temp.resolve("config/tpamod"));
      Path configPath = Files.createDirectories(this.temp.resolve("config")).resolve("tpamod/tpa_config.json");
      assertTrue(DataPaths.isReserved(world, world.resolve("death_points.json"), configPath, config));
      assertTrue(DataPaths.isReserved(world, config.resolve("homes.json"), configPath, config));
      assertTrue(DataPaths.isReserved(world, world.resolve("ops.json"), configPath, config));
      assertTrue(DataPaths.isReserved(world, configPath, configPath, config));
      assertFalse(DataPaths.isReserved(world, world.resolve("homes.json"), configPath, config));
   }
}
