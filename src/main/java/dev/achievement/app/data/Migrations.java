package dev.achievement.app.data;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;

/** One forward-only schema migration path, tracked with SQLite user_version. */
final class Migrations {
    private static final int CURRENT_VERSION = 12;

    private Migrations() {
    }

    static int currentVersion() {
        return CURRENT_VERSION;
    }

    static void apply(Connection connection) {
        try {
            int version = readVersion(connection);
            if (version > CURRENT_VERSION) {
                throw new DataAccessException(
                        "数据库版本 " + version + " 高于当前应用支持的版本 " + CURRENT_VERSION);
            }
            if (version < 1) {
                applyVersionOne(connection);
                version = 1;
            }
            if (version < 2) {
                applyVersionTwo(connection);
                version = 2;
            }
            if (version < 3) {
                applyVersionThree(connection);
                version = 3;
            }
            if (version < 4) {
                applyVersionFour(connection);
                version = 4;
            }
            if (version < 5) {
                applyVersionFive(connection);
                version = 5;
            }
            if (version < 6) {
                applyVersionSix(connection);
                version = 6;
            }
            if (version < 7) {
                applyVersionSeven(connection);
            }
            if (version < 8) applyVersionEight(connection);
            if (version < 9) {
                connection.setAutoCommit(false);
                try (Statement statement = connection.createStatement()) {
                    statement.executeUpdate("ALTER TABLE achievement_conditions ADD COLUMN target_time TEXT");
                    statement.execute("PRAGMA user_version = 9");
                    connection.commit();
                } catch (SQLException error) {
                    connection.rollback();
                    throw error;
                } finally {
                    connection.setAutoCommit(true);
                }
            }
            if (version < 10) assignIdentities(connection);
            if (version < 11) {
                connection.setAutoCommit(false);
                try (Statement s = connection.createStatement()) {
                    s.execute("CREATE TABLE IF NOT EXISTS map_positions (achievement_id INTEGER PRIMARY KEY REFERENCES achievements(id) ON DELETE CASCADE, x REAL NOT NULL, y REAL NOT NULL)");
                    s.execute("PRAGMA user_version=11");
                    connection.commit();
                } catch (SQLException ex) {
                    connection.rollback();
                    throw ex;
                } finally { connection.setAutoCommit(true); }
            }
            if (version < 12) {
                connection.setAutoCommit(false);
                try (Statement s = connection.createStatement()) {
                    s.execute("CREATE TABLE IF NOT EXISTS achievement_icons(achievement_id INTEGER PRIMARY KEY REFERENCES achievements(id) ON DELETE CASCADE, icon TEXT NOT NULL)");
                    s.execute("PRAGMA user_version=12");
                    connection.commit();
                } catch (SQLException ex) {
                    connection.rollback();
                    throw ex;
                } finally { connection.setAutoCommit(true); }
            }
        } catch (SQLException error) {
            throw new DataAccessException("数据库迁移失败", error);
        }
    }

    private static void assignIdentities(Connection c) throws SQLException {
        c.setAutoCommit(false);
        try (Statement s = c.createStatement()) {
            for (String table : java.util.List.of("achievements", "condition_progress_history")) {
                String keys = table + "_keys";
                s.execute("CREATE TABLE IF NOT EXISTS " + keys + "(id INTEGER PRIMARY KEY REFERENCES " + table + "(id) ON DELETE CASCADE, uid TEXT UNIQUE NOT NULL)");
                String identity = table.equals("achievements") ? "CASE WHEN builtin=1 THEN 'builtin-'||id ELSE lower(hex(randomblob(16))) END" : "lower(hex(randomblob(16)))";
                s.execute("INSERT INTO "+keys+" SELECT id,"+identity+" FROM "+table+" WHERE id NOT IN (SELECT id FROM "+keys+")");
                s.execute("CREATE TRIGGER IF NOT EXISTS assign_"+keys+" AFTER INSERT ON "+table+" BEGIN INSERT INTO "+keys+" VALUES(new.id,lower(hex(randomblob(16)))); END");
            }
            s.execute("PRAGMA user_version=10");
            c.commit();
        } catch (SQLException error) {
            c.rollback();
            throw error;
        } finally {
            c.setAutoCommit(true);
        }
    }

    private static int readVersion(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet keys = statement.executeQuery("PRAGMA user_version")) {
            return keys.next() ? keys.getInt(1) : 0;
        }
    }

    private static void applyVersionOne(Connection connection) throws SQLException {
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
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
                statement.executeUpdate(
                        "CREATE INDEX idx_achievements_category ON achievements(category_id)");
            }
            seedDefaults(connection, Instant.now());
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA user_version = 1");
            }
            connection.commit();
        } catch (RuntimeException | SQLException error) {
            connection.rollback();
            throw error;
        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }

    private static void applyVersionTwo(Connection connection) throws SQLException {
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            try (Statement statement = connection.createStatement()) {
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
                statement.execute("PRAGMA user_version = 2");
            }
            connection.commit();
        } catch (RuntimeException | SQLException error) {
            connection.rollback();
            throw error;
        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }

    private static void applyVersionThree(Connection connection) throws SQLException {
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            try (Statement statement = connection.createStatement()) {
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
                statement.execute("PRAGMA user_version = 3");
            }
            connection.commit();
        } catch (RuntimeException | SQLException error) {
            connection.rollback();
            throw error;
        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }

    private static void applyVersionFour(Connection connection) throws SQLException {
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                        CREATE TABLE achievement_conditions_v4 (
                            achievement_id INTEGER PRIMARY KEY
                                REFERENCES achievements(id) ON DELETE CASCADE,
                            condition_type TEXT NOT NULL
                                CHECK (condition_type IN ('COUNTER', 'ACHIEVEMENT_COUNT')),
                            target_value INTEGER NOT NULL CHECK (target_value > 0),
                            current_value INTEGER NOT NULL DEFAULT 0 CHECK (current_value >= 0),
                            unit TEXT NOT NULL DEFAULT '',
                            created_at TEXT NOT NULL,
                            updated_at TEXT NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        INSERT INTO achievement_conditions_v4
                            (achievement_id, condition_type, target_value, current_value, unit, created_at, updated_at)
                        SELECT achievement_id, condition_type, target_value, current_value, unit, created_at, updated_at
                        FROM achievement_conditions
                        """);
                statement.executeUpdate("DROP TABLE achievement_conditions");
                statement.executeUpdate(
                        "ALTER TABLE achievement_conditions_v4 RENAME TO achievement_conditions");
                statement.execute("PRAGMA user_version = 4");
            }
            connection.commit();
        } catch (RuntimeException | SQLException error) {
            connection.rollback();
            throw error;
        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }

    private static void applyVersionFive(Connection connection) throws SQLException {
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                        ALTER TABLE achievement_conditions
                        ADD COLUMN scope_rarity TEXT
                            CHECK (scope_rarity IN ('COMMON', 'RARE'))
                        """);
                statement.execute("PRAGMA user_version = 5");
            }
            connection.commit();
        } catch (RuntimeException | SQLException error) {
            connection.rollback();
            throw error;
        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }

    private static void applyVersionSix(Connection connection) throws SQLException {
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                        CREATE TABLE achievement_conditions_v6 (
                            achievement_id INTEGER PRIMARY KEY
                                REFERENCES achievements(id) ON DELETE CASCADE,
                            condition_type TEXT NOT NULL
                                CHECK (condition_type IN ('COUNTER', 'ACHIEVEMENT_COUNT', 'DATE')),
                            target_value INTEGER NOT NULL CHECK (target_value > 0),
                            current_value INTEGER NOT NULL DEFAULT 0 CHECK (current_value >= 0),
                            unit TEXT NOT NULL DEFAULT '',
                            scope_rarity TEXT CHECK (scope_rarity IN ('COMMON', 'RARE')),
                            target_date TEXT,
                            created_at TEXT NOT NULL,
                            updated_at TEXT NOT NULL,
                            CHECK (condition_type <> 'DATE' OR target_date IS NOT NULL),
                            CHECK (condition_type = 'DATE' OR target_date IS NULL)
                        )
                        """);
                statement.executeUpdate("""
                        INSERT INTO achievement_conditions_v6
                            (achievement_id, condition_type, target_value, current_value, unit,
                             scope_rarity, target_date, created_at, updated_at)
                        SELECT achievement_id, condition_type, target_value, current_value, unit,
                               scope_rarity, NULL, created_at, updated_at
                        FROM achievement_conditions
                        """);
                statement.executeUpdate("DROP TABLE achievement_conditions");
                statement.executeUpdate(
                        "ALTER TABLE achievement_conditions_v6 RENAME TO achievement_conditions");
                statement.execute("PRAGMA user_version = 6");
            }
            connection.commit();
        } catch (RuntimeException | SQLException error) {
            connection.rollback();
            throw error;
        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }

    private static void applyVersionSeven(Connection connection) throws SQLException {
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                        CREATE TABLE condition_progress_history (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            achievement_id INTEGER NOT NULL
                                REFERENCES achievements(id) ON DELETE CASCADE,
                            before_value INTEGER NOT NULL CHECK (before_value >= 0),
                            after_value INTEGER NOT NULL CHECK (after_value >= 0),
                            completed INTEGER NOT NULL DEFAULT 0 CHECK (completed IN (0, 1)),
                            recorded_at TEXT NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        CREATE INDEX idx_condition_progress_history_achievement
                        ON condition_progress_history(achievement_id)
                        """);
                statement.execute("PRAGMA user_version = 7");
            }
            connection.commit();
        } catch (RuntimeException | SQLException error) {
            connection.rollback();
            throw error;
        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }

    private static void applyVersionEight(Connection c) throws SQLException {
        c.setAutoCommit(false);
        try (Statement s = c.createStatement()) {
            s.executeUpdate("""
                CREATE TABLE map_links (
                    child INTEGER PRIMARY KEY REFERENCES achievements(id) ON DELETE CASCADE,
                    parent INTEGER NOT NULL REFERENCES achievements(id) ON DELETE CASCADE,
                    CHECK (child <> parent))
                """);
            s.execute("PRAGMA user_version = 8");
            c.commit();
        } catch (SQLException e) {
            c.rollback();
            throw e;
        } finally {
            c.setAutoCommit(true);
        }
    }

    private static void seedDefaults(Connection connection, Instant now) throws SQLException {
        String timestamp = now.toString();
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO categories
                    (id, name, description, system, builtin, sort_order, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            addCategory(statement, 1, "里程碑", "那些让你确认自己在前进的时刻。", false, true, 10, timestamp);
            addCategory(statement, 2, "创造", "把想法做成作品。", false, true, 20, timestamp);
            addCategory(statement, 3, "未分类", "分类被删除后，成就保留在这里。", true, true, 999, timestamp);
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO achievements
                    (id, category_id, title, description, rarity, hidden, builtin, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            addAchievement(statement, 1, 1,
                    "第一次解锁",
                    "完成成就系统中的第一个成就。",
                    "COMMON", false, true, timestamp);
            addAchievement(statement, 2, 2,
                    "独立开发者",
                    "从零开始完成并发布一个属于自己的作品。",
                    "RARE", false, true, timestamp);
        }
    }

    private static void addCategory(PreparedStatement statement, long id, String name, String description,
                                    boolean system, boolean builtin, int sortOrder, String timestamp)
            throws SQLException {
        statement.setLong(1, id);
        statement.setString(2, name);
        statement.setString(3, description);
        statement.setInt(4, system ? 1 : 0);
        statement.setInt(5, builtin ? 1 : 0);
        statement.setInt(6, sortOrder);
        statement.setString(7, timestamp);
        statement.setString(8, timestamp);
        statement.executeUpdate();
    }

    private static void addAchievement(PreparedStatement statement, long id, long categoryId,
                                       String title, String description, String rarity,
                                       boolean hidden, boolean builtin, String timestamp)
            throws SQLException {
        statement.setLong(1, id);
        statement.setLong(2, categoryId);
        statement.setString(3, title);
        statement.setString(4, description);
        statement.setString(5, rarity);
        statement.setInt(6, hidden ? 1 : 0);
        statement.setInt(7, builtin ? 1 : 0);
        statement.setString(8, timestamp);
        statement.setString(9, timestamp);
        statement.executeUpdate();
    }
}
