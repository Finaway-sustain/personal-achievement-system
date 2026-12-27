package dev.achievement.app.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Single-user local SQLite database. The application uses one shared
 * connection; the UI performs short operations on the JavaFX thread.
 */
public final class Database implements AutoCloseable {
    private final Connection connection;
    private final Path path;

    private Database(Connection connection, Path path) {
        this.connection = connection;
        this.path = path;
    }

    public static Database open(Path path) {
        if (path == null) {
            throw new IllegalArgumentException("path");
        }
        boolean memory = ":memory:".equals(path.toString());
        if (!memory && path.getParent() != null) {
            try {
                Files.createDirectories(path.getParent());
            } catch (IOException error) {
                throw new DataAccessException("无法创建数据目录: " + path.getParent(), error);
            }
        }
        String url = memory ? "jdbc:sqlite::memory:" : "jdbc:sqlite:" + path.toAbsolutePath();
        Connection connection = null;
        try {
            connection = DriverManager.getConnection(url);
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
                statement.execute("PRAGMA busy_timeout = 5000");
                if (!memory) {
                    statement.execute("PRAGMA journal_mode = WAL");
                    statement.execute("PRAGMA synchronous = NORMAL");
                }
            }
            Migrations.apply(connection);
            return new Database(connection, path);
        } catch (SQLException error) {
            closeQuietly(connection);
            throw new DataAccessException("无法打开数据库: " + path, error);
        } catch (RuntimeException error) {
            closeQuietly(connection);
            throw error;
        }
    }

    private static void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException ignored) {
            // Preserve the migration/opening failure.
        }
    }

    Connection connection() {
        return connection;
    }

    public Path path() {
        return path;
    }

    public static int currentSchemaVersion() {
        return Migrations.currentVersion();
    }

    /**
     * Copies the open database into a consistent standalone SQLite file.
     * All writes are performed on the JavaFX thread, so the checkpoint and
     * copy run without a concurrent writer in this single-user application.
     */
    public void backupTo(Path target) {
        if (target == null) {
            throw new IllegalArgumentException("target");
        }
        if (":memory:".equals(path.toString())) {
            throw new IllegalStateException("内存数据库不支持备份到文件");
        }
        Path sourcePath = path.toAbsolutePath().normalize();
        Path targetPath = target.toAbsolutePath().normalize();
        if (sourcePath.equals(targetPath)) {
            throw new IllegalArgumentException("备份文件不能覆盖当前数据库");
        }
        try {
            if (connection.getAutoCommit() == false) {
                throw new IllegalStateException("有未完成的数据库操作，暂时不能备份");
            }
            Path parent = targetPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA wal_checkpoint(TRUNCATE)");
            }
            Path temp = Files.createTempFile(
                    parent == null ? Path.of(".") : parent, "achievement-backup-", ".tmp");
            try {
                Files.copy(sourcePath, temp, StandardCopyOption.REPLACE_EXISTING);
                Files.move(temp, targetPath, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException error) {
            throw new DataAccessException("备份数据文件失败", error);
        } catch (SQLException error) {
            throw new DataAccessException("备份数据文件失败", error);
        }
    }

    public void inTransaction(Runnable work) {
        try {
            connection.setAutoCommit(false);
        } catch (SQLException error) {
            throw new DataAccessException("无法开始数据库事务", error);
        }
        try {
            work.run();
            connection.commit();
        } catch (RuntimeException error) {
            rollbackQuietly();
            throw error;
        } catch (SQLException error) {
            rollbackQuietly();
            throw new DataAccessException("数据库事务提交失败", error);
        } finally {
            try {
                connection.setAutoCommit(true);
            } catch (SQLException ignored) {
                // The connection is already unusable; the caller gets the primary failure.
            }
        }
    }

    private void rollbackQuietly() {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // Preserve the primary exception.
        }
    }

    @Override
    public void close() {
        try {
            if (!connection.isClosed()) {
                connection.close();
            }
        } catch (SQLException error) {
            throw new DataAccessException("关闭数据库失败", error);
        }
    }
}
