package dev.achievement.app;

import dev.achievement.app.data.Database;
import dev.achievement.app.data.MapLinks;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class MapLinksTest {
    @Test
    void pinnedPositionSurvivesRestartAndJsonMerge(@TempDir Path dir) throws Exception {
        Path file=dir.resolve("layout.db"), json=dir.resolve("layout.json");
        var pin=new MapLinks.Position(-42, 125.5);
        try (var db=Database.open(file)) {
            new MapLinks(db).position(1,pin);
            new dev.achievement.app.data.JsonTransfer(db).exportFile(json);
        }
        try (var db=Database.open(file)) {
            var links=new MapLinks(db);
            assertEquals(pin,links.positions().get(1L));
            links.position(1,null);
            assertTrue(links.positions().isEmpty());
            var transfer=new dev.achievement.app.data.JsonTransfer(db);
            var document=java.nio.file.Files.readString(json);
            db.inTransaction(() -> transfer.merge(document));
            assertEquals(pin,links.positions().get(1L));
            var local=new MapLinks.Position(30,50);
            links.position(1,local);
            db.inTransaction(() -> transfer.merge(document));
            assertEquals(local,links.positions().get(1L));
            new dev.achievement.app.data.AchievementRepository(db).delete(1);
            assertTrue(links.positions().isEmpty());
        }
    }

    @Test
    void versionSevenMigratesAndLinksSurviveRestartButNotDeletion(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("map.db");
        try (var db = Database.open(file)) { assertTrue(new MapLinks(db).read().isEmpty()); }
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.execute("ALTER TABLE achievement_conditions DROP COLUMN target_time");
            s.execute("DROP TABLE map_links");
            s.execute("PRAGMA user_version=7");
        }
        try (var db = Database.open(file)) {
            var links = new MapLinks(db);
            links.set(2, 1L);
            assertThrows(IllegalArgumentException.class, () -> links.set(1, 2L));
            assertThrows(IllegalArgumentException.class, () -> links.set(2, 2L));
            assertEquals(Map.of(2L, 1L), links.read());
            links.set(2, null);
            assertTrue(links.read().isEmpty());
            links.set(2, 1L);
        }
        try (var db = Database.open(file)) {
            assertEquals(Map.of(2L, 1L), new MapLinks(db).read());
            new dev.achievement.app.data.AchievementRepository(db).delete(1);
            assertTrue(new MapLinks(db).read().isEmpty());
        }
    }
}
