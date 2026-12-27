package dev.achievement.app;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.ConditionRepository;
import dev.achievement.app.data.Database;
import dev.achievement.app.data.HotkeyRepository;
import dev.achievement.app.data.ProgressHistoryRepository;
import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.ConditionDraft;
import dev.achievement.app.domain.ConditionType;
import dev.achievement.app.domain.Rarity;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MigrationCompatibilityTest {
    @Test
    void versionEightDatesKeepMidnightAfterMigration() throws Exception {
        Path file = tempDir.resolve("v8-date.db");
        try (Database db = Database.open(file)) {
            new ConditionRepository(db).insert(1, ConditionDraft.date(java.time.LocalDate.of(2030, 5, 1)), 0, Instant.now());
        }
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.execute("ALTER TABLE achievement_conditions DROP COLUMN target_time");
            s.execute("PRAGMA user_version = 8");
        }
        try (Database db = Database.open(file)) {
            var condition = new ConditionRepository(db).findByAchievement(1).orElseThrow();
            assertEquals(java.time.LocalDateTime.of(2030, 5, 1, 0, 0), condition.targetDateTime());
        }
    }

    @TempDir
    Path tempDir;

    @Test
    void versionOneDatabaseReceivesLaterMigrationsWithoutLosingData() throws Exception {
        Path path = tempDir.resolve("legacy.db");
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + path.toAbsolutePath())) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                        CREATE TABLE categories (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            name TEXT NOT NULL COLLATE NOCASE UNIQUE,
                            description TEXT NOT NULL DEFAULT '',
                            system INTEGER NOT NULL DEFAULT 0 CHECK (system IN (0, 1)),
                            builtin INTEGER NOT NULL DEFAULT 0 CHECK (builtin IN (0, 1)),
                            sort_order INTEGER NOT NULL DEFAULT 0,
                            created_at TEXT NOT NULL,
                            updated_at TEXT NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE achievements (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            category_id INTEGER NOT NULL REFERENCES categories(id) ON DELETE RESTRICT,
                            title TEXT NOT NULL,
                            description TEXT NOT NULL DEFAULT '',
                            rarity TEXT NOT NULL CHECK (rarity IN ('COMMON', 'RARE')),
                            hidden INTEGER NOT NULL DEFAULT 0 CHECK (hidden IN (0, 1)),
                            builtin INTEGER NOT NULL DEFAULT 0 CHECK (builtin IN (0, 1)),
                            created_at TEXT NOT NULL,
                            updated_at TEXT NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE completions (
                            achievement_id INTEGER PRIMARY KEY
                                REFERENCES achievements(id) ON DELETE CASCADE,
                            completed_at TEXT NOT NULL,
                            trigger_type TEXT NOT NULL
                                CHECK (trigger_type IN ('MANUAL', 'HOTKEY', 'AUTOMATIC'))
                        )
                        """);
                statement.executeUpdate("""
                        INSERT INTO categories
                            (id, name, description, system, builtin, sort_order, created_at, updated_at)
                        VALUES (1, '旧分类', '', 0, 0, 10, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z')
                        """);
                statement.executeUpdate("""
                        INSERT INTO achievements
                            (id, category_id, title, description, rarity, hidden, builtin, created_at, updated_at)
                        VALUES (1, 1, '旧成就', '旧数据', 'COMMON', 0, 0,
                                '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z')
                        """);
                statement.executeUpdate("""
                        INSERT INTO completions (achievement_id, completed_at, trigger_type)
                        VALUES (1, '2026-01-02T00:00:00Z', 'MANUAL')
                        """);
                statement.execute("PRAGMA user_version = 1");
            }
        }

        try (Database database = Database.open(path)) {
            var transfer = new dev.achievement.app.data.JsonTransfer(database);
            Path snapshot = tempDir.resolve("migrated.json");
            transfer.exportFile(snapshot);
            String json = java.nio.file.Files.readString(snapshot);
            assertTrue(java.util.regex.Pattern.compile("\"uid\":\"[0-9a-f]{32}\"").matcher(json).find());
            database.inTransaction(() -> assertEquals(0, transfer.merge(json)));
            List<Achievement> achievements = new AchievementRepository(database).findAll();
            assertEquals(1, achievements.size());
            Achievement legacy = achievements.get(0);
            assertTrue(legacy.completed());
            assertEquals("旧成就", legacy.title());
            assertTrue(new HotkeyRepository(database).findAll().isEmpty());
            assertTrue(new ConditionRepository(database).findByAchievement(1).isEmpty());
            assertTrue(new ProgressHistoryRepository(database).findByAchievement(1).isEmpty());
        }
    }

    @Test
    void versionThreeConditionsArePreservedAndAcceptCountConditions() throws Exception {
        Path path = tempDir.resolve("version-three.db");
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + path.toAbsolutePath())) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                        CREATE TABLE categories (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            name TEXT NOT NULL COLLATE NOCASE UNIQUE,
                            description TEXT NOT NULL DEFAULT '',
                            system INTEGER NOT NULL DEFAULT 0 CHECK (system IN (0, 1)),
                            builtin INTEGER NOT NULL DEFAULT 0 CHECK (builtin IN (0, 1)),
                            sort_order INTEGER NOT NULL DEFAULT 0,
                            created_at TEXT NOT NULL,
                            updated_at TEXT NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE achievements (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            category_id INTEGER NOT NULL REFERENCES categories(id) ON DELETE RESTRICT,
                            title TEXT NOT NULL,
                            description TEXT NOT NULL DEFAULT '',
                            rarity TEXT NOT NULL CHECK (rarity IN ('COMMON', 'RARE')),
                            hidden INTEGER NOT NULL DEFAULT 0 CHECK (hidden IN (0, 1)),
                            builtin INTEGER NOT NULL DEFAULT 0 CHECK (builtin IN (0, 1)),
                            created_at TEXT NOT NULL,
                            updated_at TEXT NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE completions (
                            achievement_id INTEGER PRIMARY KEY
                                REFERENCES achievements(id) ON DELETE CASCADE,
                            completed_at TEXT NOT NULL,
                            trigger_type TEXT NOT NULL
                                CHECK (trigger_type IN ('MANUAL', 'HOTKEY', 'AUTOMATIC'))
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE hotkeys (
                            achievement_id INTEGER PRIMARY KEY
                                REFERENCES achievements(id) ON DELETE CASCADE,
                            modifiers INTEGER NOT NULL,
                            virtual_key INTEGER NOT NULL,
                            key_label TEXT NOT NULL,
                            created_at TEXT NOT NULL,
                            UNIQUE (modifiers, virtual_key)
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE achievement_conditions (
                            achievement_id INTEGER PRIMARY KEY
                                REFERENCES achievements(id) ON DELETE CASCADE,
                            condition_type TEXT NOT NULL
                                CHECK (condition_type IN ('COUNTER')),
                            target_value INTEGER NOT NULL CHECK (target_value > 0),
                            current_value INTEGER NOT NULL DEFAULT 0 CHECK (current_value >= 0),
                            unit TEXT NOT NULL DEFAULT '',
                            created_at TEXT NOT NULL,
                            updated_at TEXT NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        INSERT INTO categories
                            (id, name, description, system, builtin, sort_order, created_at, updated_at)
                        VALUES (1, '旧分类', '', 0, 0, 10, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z')
                        """);
                statement.executeUpdate("""
                        INSERT INTO achievements
                            (id, category_id, title, description, rarity, hidden, builtin, created_at, updated_at)
                        VALUES
                            (1, 1, '旧计数成就', '', 'COMMON', 0, 0,
                                '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z'),
                            (2, 1, '待添加的元成就', '', 'COMMON', 0, 0,
                                '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z')
                        """);
                statement.executeUpdate("""
                        INSERT INTO achievement_conditions
                            (achievement_id, condition_type, target_value, current_value, unit,
                             created_at, updated_at)
                        VALUES (1, 'COUNTER', 5, 2, '本',
                                '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z')
                        """);
                statement.execute("PRAGMA user_version = 3");
            }
        }

        try (Database database = Database.open(path)) {
            ConditionRepository conditions = new ConditionRepository(database);
            var preserved = conditions.findByAchievement(1).orElseThrow();
            assertEquals(ConditionType.COUNTER, preserved.type());
            assertEquals(5, preserved.targetValue());
            assertEquals(2, preserved.currentValue());
            assertEquals("本", preserved.unit());

            conditions.insert(2, new ConditionDraft(ConditionType.ACHIEVEMENT_COUNT, 3, "个"),
                    1, Instant.parse("2026-01-03T00:00:00Z"));
            var meta = conditions.findByAchievement(2).orElseThrow();
            assertEquals(ConditionType.ACHIEVEMENT_COUNT, meta.type());
            assertEquals(1, meta.currentValue());
            assertEquals(null, meta.rarityScope());
            assertEquals(null, meta.targetDate());
        }
    }

    @Test
    void versionFiveScopedConditionSurvivesDateMigration() throws Exception {
        Path path = tempDir.resolve("version-five.db");
        try (Database ignored = Database.open(path)) {
            // Create the default v6 database first, then replace only the condition
            // table/user_version with the v5 shape this migration must preserve.
        }
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + path.toAbsolutePath());
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("DROP TABLE map_links");
            statement.executeUpdate("DROP TABLE condition_progress_history");
            statement.executeUpdate("DROP TABLE achievement_conditions");
            statement.executeUpdate("""
                    CREATE TABLE achievement_conditions (
                        achievement_id INTEGER PRIMARY KEY
                            REFERENCES achievements(id) ON DELETE CASCADE,
                        condition_type TEXT NOT NULL
                            CHECK (condition_type IN ('COUNTER', 'ACHIEVEMENT_COUNT')),
                        target_value INTEGER NOT NULL CHECK (target_value > 0),
                        current_value INTEGER NOT NULL DEFAULT 0 CHECK (current_value >= 0),
                        unit TEXT NOT NULL DEFAULT '',
                        scope_rarity TEXT CHECK (scope_rarity IN ('COMMON', 'RARE')),
                        created_at TEXT NOT NULL,
                        updated_at TEXT NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    INSERT INTO achievement_conditions
                        (achievement_id, condition_type, target_value, current_value, unit,
                         scope_rarity, created_at, updated_at)
                    VALUES (1, 'ACHIEVEMENT_COUNT', 5, 1, '个', 'RARE',
                            '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z')
                    """);
            statement.execute("PRAGMA user_version = 5");
        }

        try (Database database = Database.open(path)) {
            var condition = new ConditionRepository(database).findByAchievement(1).orElseThrow();
            assertEquals(ConditionType.ACHIEVEMENT_COUNT, condition.type());
            assertEquals(5, condition.targetValue());
            assertEquals(1, condition.currentValue());
            assertEquals(Rarity.RARE, condition.rarityScope());
            assertEquals(null, condition.targetDate());
        }
    }
}
