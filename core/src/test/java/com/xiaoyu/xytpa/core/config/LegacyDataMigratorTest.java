package com.xiaoyu.xytpa.core.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyDataMigratorTest {
   @TempDir
   Path temp;

   @Test
   void migratesLegacyFileOnceAndWritesMarker() throws Exception {
      Path config = Files.createDirectories(this.temp.resolve("config/tpamod"));
      Path world = Files.createDirectories(this.temp.resolve("world/tpamod"));
      Path legacy = config.resolve("homes.json");
      Files.writeString(legacy, "{\"legacy\":true}");
      LegacyDataMigrator migrator = new LegacyDataMigrator(config);

      Path result = migrator.migrateLegacy("homes.json", world, false).path();
      assertEquals(world.resolve("homes.json"), result);
      assertEquals("{\"legacy\":true}", Files.readString(result));
      assertTrue(Files.isRegularFile(config.resolve(".legacy-data-migrated-homes.json")));

      Files.writeString(legacy, "{\"legacy\":false}");
      migrator.migrateLegacy("homes.json", world, false);
      assertEquals("{\"legacy\":true}", Files.readString(result));
   }

   @Test
   void customPathSkipsMigration() throws Exception {
      Path config = Files.createDirectories(this.temp.resolve("config/tpamod"));
      Path world = Files.createDirectories(this.temp.resolve("world/tpamod"));
      Files.writeString(config.resolve("homes.json"), "{}");
      LegacyDataMigrator migrator = new LegacyDataMigrator(config);

      Path result = migrator.migrateLegacy("homes.json", world, true).path();
      assertEquals(world.resolve("homes.json"), result);
      assertFalse(Files.exists(result));
      assertFalse(Files.exists(config.resolve(".legacy-data-migrated-homes.json")));
   }

   @Test
   void legacyOrDefaultPrefersExistingLegacyFile() throws Exception {
      Path config = Files.createDirectories(this.temp.resolve("config/tpamod"));
      Path world = Files.createDirectories(this.temp.resolve("world/tpamod"));
      LegacyDataMigrator migrator = new LegacyDataMigrator(config);
      assertEquals(world.resolve("death_points.json"), migrator.legacyOrDefault("death_points.json", world));
      Files.writeString(config.resolve("death_points.json"), "{}");
      assertEquals(config.resolve("death_points.json"), migrator.legacyOrDefault("death_points.json", world));
   }
}
