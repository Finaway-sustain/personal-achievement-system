package dev.achievement.app;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.CategoryRepository;
import dev.achievement.app.data.ConditionRepository;
import dev.achievement.app.data.Database;
import dev.achievement.app.data.HotkeyRepository;
import dev.achievement.app.domain.AchievementDraft;
import dev.achievement.app.domain.Rarity;
import dev.achievement.app.service.AchievementService;
import dev.achievement.app.service.BackupService;
import dev.achievement.app.service.CategoryService;
import dev.achievement.app.service.HotkeyBindingService;
import dev.achievement.app.service.ValidationException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackupRestoreTest {
    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

    @TempDir
    Path tempDir;

    private Database database;
    private Path databasePath;
    private CategoryService categoryService;
    private AchievementService achievementService;
    private BackupService backupService;

    @BeforeEach
    void setUp() {
        databasePath = tempDir.resolve("achievements.db");
        database = Database.open(databasePath);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        CategoryRepository categoryRepository = new CategoryRepository(database);
        AchievementRepository achievementRepository = new AchievementRepository(database);
        ConditionRepository conditionRepository = new ConditionRepository(database);
        HotkeyRepository hotkeyRepository = new HotkeyRepository(database);
        categoryService = new CategoryService(database, categoryRepository, achievementRepository, clock);
        achievementService = new AchievementService(
                database, achievementRepository, categoryRepository, conditionRepository, clock);
        new HotkeyBindingService(hotkeyRepository, achievementRepository, clock);
        backupService = new BackupService(database);
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            database.close();
        }
    }

    @Test
    void backupCreatesStandaloneCopyWithCurrentSchemaAndData() throws Exception {
        long id = create("备份内容");
        Path backup = tempDir.resolve("manual-backup.db");
        backupService.backupTo(backup);

        assertEquals(Database.currentSchemaVersion(), userVersion(backup));
        assertTrue(Files.isRegularFile(backup));
        try (Database backupDatabase = Database.open(backup)) {
            AchievementService backupAchievements = serviceFor(backupDatabase);
            assertTrue(backupAchievements.findAchievement(id).isPresent());
            assertEquals(3, backupAchievements.listAchievements().size());
        }
    }

    @Test
    void restorePreparationStagesBackupAndKeepsSafetyCopy() throws Exception {
        long original = create("恢复前");
        Path backup = tempDir.resolve("restore-source.db");
        backupService.backupTo(backup);
        long added = create("恢复前新增");

        BackupService.PreparedRestore prepared = backupService.prepareRestore(backup);

        assertTrue(Files.isRegularFile(prepared.pendingFile()));
        assertTrue(Files.isRegularFile(prepared.safetyBackup()));
        assertFalse(prepared.pendingFile().equals(prepared.safetyBackup()));
        try (Database pending = Database.open(prepared.pendingFile())) {
            AchievementService staged = serviceFor(pending);
            assertEquals(3, staged.listAchievements().size());
            assertTrue(staged.findAchievement(original).isPresent());
            assertTrue(staged.findAchievement(added).isEmpty());
        }
        try (Database safety = Database.open(prepared.safetyBackup())) {
            AchievementService previous = serviceFor(safety);
            assertEquals(4, previous.listAchievements().size());
            assertTrue(previous.findAchievement(added).isPresent());
        }
    }

    @Test
    void pendingRestoreReplacesDatabaseOnNextOpen() throws Exception {
        long original = create("待恢复");
        Path backup = tempDir.resolve("restore-source.db");
        backupService.backupTo(backup);
        create("恢复后应消失");
        BackupService.PreparedRestore prepared = backupService.prepareRestore(backup);
        assertEquals(prepared.pendingFile(), BackupService.pendingPath(databasePath));

        database.close();
        database = null;
        assertTrue(BackupService.applyPendingRestore(databasePath));
        assertFalse(Files.exists(BackupService.pendingPath(databasePath)));

        database = Database.open(databasePath);
        AchievementService restored = serviceFor(database);
        assertEquals(3, restored.listAchievements().size());
        assertTrue(restored.findAchievement(original).isPresent());
        assertEquals("待恢复", restored.findAchievement(original).orElseThrow().title());
    }

    @Test
    void applyWithoutPendingRestoreDoesNothing() {
        assertFalse(BackupService.applyPendingRestore(databasePath));
    }

    @Test
    void invalidFilesAreRejected() throws Exception {
        Path empty = tempDir.resolve("empty.db");
        Files.write(empty, new byte[0]);
        assertThrows(ValidationException.class, () -> backupService.prepareRestore(empty));

        Path text = tempDir.resolve("text.db");
        Files.writeString(text, "not a sqlite database");
        assertThrows(ValidationException.class, () -> backupService.prepareRestore(text));

        Path foreign = tempDir.resolve("foreign.db");
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + foreign.toAbsolutePath());
             Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA user_version = 1");
            statement.execute("CREATE TABLE unrelated (id INTEGER PRIMARY KEY)");
        }
        assertThrows(ValidationException.class, () -> backupService.prepareRestore(foreign));
    }

    @Test
    void currentDatabaseAndRepeatedPendingRestoreAreRejected() {
        assertThrows(ValidationException.class,
                () -> backupService.prepareRestore(databasePath));

        create("当前");
        Path backup = tempDir.resolve("restore-source.db");
        backupService.backupTo(backup);
        backupService.prepareRestore(backup);
        assertThrows(ValidationException.class, () -> backupService.prepareRestore(backup));
    }

    @Test
    void backupCannotOverwriteCurrentDatabase() {
        assertThrows(IllegalArgumentException.class, () -> backupService.backupTo(databasePath));
    }

    private long create(String title) {
        long categoryId = categoryService.listCategories().stream()
                .filter(category -> category.name().equals("创造"))
                .findFirst()
                .orElseThrow()
                .id();
        return achievementService.createAchievement(new AchievementDraft(
                categoryId, title, "", Rarity.COMMON, false));
    }

    private AchievementService serviceFor(Database database) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        return new AchievementService(
                database,
                new AchievementRepository(database),
                new CategoryRepository(database),
                new ConditionRepository(database),
                clock);
    }

    private static int userVersion(Path path) throws Exception {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + path.toAbsolutePath());
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("PRAGMA user_version")) {
            return rows.next() ? rows.getInt(1) : -1;
        }
    }
}
