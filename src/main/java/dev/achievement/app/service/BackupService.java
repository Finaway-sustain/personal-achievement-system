package dev.achievement.app.service;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.CategoryRepository;
import dev.achievement.app.data.ConditionRepository;
import dev.achievement.app.data.DataAccessException;
import dev.achievement.app.data.Database;
import dev.achievement.app.data.ProgressHistoryRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Set;

/**
 * Creates standalone database backups and stages a validated backup for a
 * clean replacement on the next application start.
 */
public final class BackupService {
    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final Database database;
    private final Path databasePath;

    public BackupService(Database database) {
        this.database = database;
        this.databasePath = database.path().toAbsolutePath().normalize();
    }

    public record PreparedRestore(Path pendingFile, Path safetyBackup) {
    }

    public void backupTo(Path target) {
        database.backupTo(target);
    }

    public PreparedRestore prepareRestore(Path source) {
        if (source == null) {
            throw new ValidationException("请选择备份文件");
        }
        if (":memory:".equals(database.path().toString())) {
            throw new ValidationException("当前数据库不支持恢复");
        }
        Path sourcePath = source.toAbsolutePath().normalize();
        if (sourcePath.equals(databasePath)) {
            throw new ValidationException("请选择备份文件，而不是当前数据库");
        }
        validateBackupFile(sourcePath);

        Path pending = pendingPath(databasePath);
        if (Files.exists(pending)) {
            throw new ValidationException("已有一份待恢复的备份，请先重新启动应用");
        }

        Path temp = null;
        Path staged = null;
        try {
            Path parent = databasePath.getParent();
            temp = Files.createTempFile(
                    parent == null ? Path.of(".") : parent, "achievement-restore-", ".db");
            Files.copy(sourcePath, temp, StandardCopyOption.REPLACE_EXISTING);

            Path safety;
            try (Database migrated = Database.open(temp)) {
                validateReadable(migrated);
                safety = safetyBackupPath();
                database.backupTo(safety);
                staged = Files.createTempFile(
                        parent == null ? Path.of(".") : parent, "achievement-pending-", ".db");
                migrated.backupTo(staged);
            }
            Files.move(staged, pending, StandardCopyOption.REPLACE_EXISTING);
            staged = null;
            return new PreparedRestore(pending, safety);
        } catch (IOException error) {
            throw new DataAccessException("准备恢复备份失败", error);
        } finally {
            deleteDatabaseFiles(temp);
            if (staged != null) {
                try {
                    Files.deleteIfExists(staged);
                } catch (IOException ignored) {
                    // Best-effort cleanup of a temporary file.
                }
            }
        }
    }

    public static Path pendingPath(Path databasePath) {
        Path absolute = databasePath.toAbsolutePath().normalize();
        return absolute.resolveSibling(absolute.getFileName() + ".restore-pending");
    }

    /**
     * Applies a previously prepared restore before the normal database is
     * opened. The current database and its sidecar files are replaced.
     */
    public static boolean applyPendingRestore(Path databasePath) {
        if (":memory:".equals(databasePath.toString())) {
            return false;
        }
        Path pending = pendingPath(databasePath);
        if (!Files.isRegularFile(pending)) {
            return false;
        }
        validateBackupFile(pending);
        Path absolute = databasePath.toAbsolutePath().normalize();
        try {
            Files.deleteIfExists(Path.of(absolute + "-wal"));
            Files.deleteIfExists(Path.of(absolute + "-shm"));
            Files.deleteIfExists(Path.of(absolute + "-journal"));
            Files.move(pending, absolute, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException error) {
            throw new DataAccessException("应用恢复备份失败", error);
        }
    }

    private Path safetyBackupPath() {
        String timestamp = LocalDateTime.now().format(STAMP);
        return databasePath.resolveSibling(
                databasePath.getFileName() + ".before-restore-" + timestamp + ".db");
    }

    private static void validateReadable(Database database) {
        new CategoryRepository(database).findAll();
        new AchievementRepository(database).findAll();
        new ConditionRepository(database).findByAchievement(1);
        new ProgressHistoryRepository(database).findByAchievement(1);
        new dev.achievement.app.data.MapLinks(database).read();
    }

    private static void validateBackupFile(Path source) {
        if (source == null || !Files.isRegularFile(source)) {
            throw new ValidationException("备份文件不存在");
        }
        try {
            if (Files.size(source) == 0) {
                throw new ValidationException("备份文件为空");
            }
        } catch (IOException error) {
            throw new DataAccessException("读取备份文件失败", error);
        }
        String url = "jdbc:sqlite:" + source.toAbsolutePath();
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            int version;
            try (ResultSet rows = statement.executeQuery("PRAGMA user_version")) {
                version = rows.next() ? rows.getInt(1) : 0;
            }
            if (version < 1) {
                throw new ValidationException("这不是有效的个人成就系统备份文件");
            }
            if (version > Database.currentSchemaVersion()) {
                throw new ValidationException("备份由更高版本的应用创建");
            }
            Set<String> tables = new HashSet<>();
            try (ResultSet rows = statement.executeQuery("""
                    SELECT name FROM sqlite_master
                    WHERE type = 'table'
                      AND name IN ('categories', 'achievements', 'completions')
                    """)) {
                while (rows.next()) {
                    tables.add(rows.getString(1));
                }
            }
            if (!tables.containsAll(Set.of("categories", "achievements", "completions"))) {
                throw new ValidationException("这不是有效的个人成就系统备份文件");
            }
            try (ResultSet rows = statement.executeQuery("PRAGMA quick_check")) {
                while (rows.next()) {
                    if (!"ok".equalsIgnoreCase(rows.getString(1))) {
                        throw new ValidationException("备份文件已损坏");
                    }
                }
            }
        } catch (SQLException error) {
            throw new ValidationException("无法读取备份文件");
        }
    }

    private static void deleteDatabaseFiles(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
            Files.deleteIfExists(Path.of(path + "-wal"));
            Files.deleteIfExists(Path.of(path + "-shm"));
            Files.deleteIfExists(Path.of(path + "-journal"));
        } catch (IOException ignored) {
            // Best-effort cleanup of temporary database files.
        }
    }
}
