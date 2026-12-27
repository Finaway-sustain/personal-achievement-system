package dev.achievement.app.data;

import dev.achievement.app.domain.KeyCombo;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public final class HotkeyRepository {
    private final Connection connection;

    public HotkeyRepository(Database database) {
        this.connection = database.connection();
    }

    public Map<Long, KeyCombo> findAll() {
        Map<Long, KeyCombo> bindings = new LinkedHashMap<>();
        String sql = "SELECT achievement_id, modifiers, virtual_key, key_label FROM hotkeys ORDER BY achievement_id";
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                bindings.put(rows.getLong("achievement_id"), read(rows));
            }
            return bindings;
        } catch (SQLException error) {
            throw new DataAccessException("读取快捷键绑定失败", error);
        }
    }

    public Optional<KeyCombo> findByAchievement(long achievementId) {
        String sql = "SELECT modifiers, virtual_key, key_label FROM hotkeys WHERE achievement_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, achievementId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(read(rows)) : Optional.empty();
            }
        } catch (SQLException error) {
            throw new DataAccessException("读取快捷键绑定失败", error);
        }
    }

    public Optional<Long> findOwner(KeyCombo combo) {
        String sql = "SELECT achievement_id FROM hotkeys WHERE modifiers = ? AND virtual_key = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, combo.modifiers());
            statement.setInt(2, combo.virtualKey());
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(rows.getLong(1)) : Optional.empty();
            }
        } catch (SQLException error) {
            throw new DataAccessException("检查快捷键冲突失败", error);
        }
    }

    public void save(long achievementId, KeyCombo combo, Instant now) {
        String sql = """
                INSERT INTO hotkeys (achievement_id, modifiers, virtual_key, key_label, created_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(achievement_id) DO UPDATE SET
                    modifiers = excluded.modifiers,
                    virtual_key = excluded.virtual_key,
                    key_label = excluded.key_label,
                    created_at = excluded.created_at
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, achievementId);
            statement.setInt(2, combo.modifiers());
            statement.setInt(3, combo.virtualKey());
            statement.setString(4, combo.keyLabel());
            statement.setString(5, now.toString());
            statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("保存快捷键绑定失败", error);
        }
    }

    public int delete(long achievementId) {
        String sql = "DELETE FROM hotkeys WHERE achievement_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, achievementId);
            return statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("删除快捷键绑定失败", error);
        }
    }

    private static KeyCombo read(ResultSet rows) throws SQLException {
        return new KeyCombo(
                rows.getInt("modifiers"),
                rows.getInt("virtual_key"),
                rows.getString("key_label")
        );
    }
}
