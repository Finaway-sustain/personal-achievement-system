package dev.achievement.app.data;

import dev.achievement.app.domain.ProgressHistoryEntry;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class ProgressHistoryRepository {
    private final Connection connection;

    public ProgressHistoryRepository(Database database) {
        this.connection = database.connection();
    }

    public void insert(long achievementId, int beforeValue, int afterValue, boolean completed,
                       Instant recordedAt) {
        String sql = """
                INSERT INTO condition_progress_history
                    (achievement_id, before_value, after_value, completed, recorded_at)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, achievementId);
            statement.setInt(2, beforeValue);
            statement.setInt(3, afterValue);
            statement.setInt(4, completed ? 1 : 0);
            statement.setString(5, recordedAt.toString());
            statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("保存进度历史失败", error);
        }
    }

    public List<ProgressHistoryEntry> findByAchievement(long achievementId) {
        String sql = """
                SELECT id, achievement_id, before_value, after_value, completed, recorded_at
                FROM condition_progress_history
                WHERE achievement_id = ?
                ORDER BY id DESC
                """;
        List<ProgressHistoryEntry> entries = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, achievementId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    entries.add(new ProgressHistoryEntry(
                            rows.getLong("id"),
                            rows.getLong("achievement_id"),
                            rows.getInt("before_value"),
                            rows.getInt("after_value"),
                            rows.getInt("completed") == 1,
                            Instant.parse(rows.getString("recorded_at"))
                    ));
                }
            }
            // Imported records may have been inserted after more recent local entries.
            entries.sort(java.util.Comparator.comparing(ProgressHistoryEntry::recordedAt).reversed());
            return entries;
        } catch (SQLException error) {
            throw new DataAccessException("读取进度历史失败", error);
        }
    }

    public void correct(ProgressHistoryEntry entry, ProgressHistoryEntry next, int value, boolean completed) {
        try (var change = connection.prepareStatement("""
                UPDATE condition_progress_history SET after_value=?, completed=?
                WHERE id=? AND achievement_id=? AND after_value=?
                """)) {
            change.setInt(1, value);
            change.setBoolean(2, completed || entry.completed());
            change.setLong(3, entry.id());
            change.setLong(4, entry.achievementId());
            change.setInt(5, entry.afterValue());
            if (change.executeUpdate() != 1) throw new DataAccessException("记录已变更，请重新打开历史");
            if (next == null) return;
            try (var link = connection.prepareStatement("""
                    UPDATE condition_progress_history SET before_value=? WHERE id=? AND achievement_id=?
                    """)) {
                link.setInt(1, value);
                link.setLong(2, next.id());
                link.setLong(3, entry.achievementId());
                if (link.executeUpdate() != 1) throw new DataAccessException("找不到下一条进度记录");
            }
        } catch (SQLException error) {
            throw new DataAccessException("修改历史记录失败", error);
        }
    }

    public void deleteByAchievement(long achievementId) {
        String sql = "DELETE FROM condition_progress_history WHERE achievement_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, achievementId);
            statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("删除进度历史失败", error);
        }
    }
}
