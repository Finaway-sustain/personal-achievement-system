package dev.achievement.app.data;

import dev.achievement.app.domain.AchievementCondition;
import dev.achievement.app.domain.ConditionDraft;
import dev.achievement.app.domain.ConditionType;
import dev.achievement.app.domain.Rarity;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;

public final class ConditionRepository {
    private final Connection connection;

    public ConditionRepository(Database database) {
        this.connection = database.connection();
    }

    public Optional<AchievementCondition> findByAchievement(long achievementId) {
        String sql = """
                SELECT condition_type, target_value, current_value, unit, scope_rarity, target_time, target_date
                FROM achievement_conditions
                WHERE achievement_id = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, achievementId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(read(rows)) : Optional.empty();
            }
        } catch (SQLException error) {
            throw new DataAccessException("读取自动条件失败", error);
        }
    }

    public void insert(long achievementId, ConditionDraft draft, int currentValue, Instant now) {
        String sql = """
                INSERT INTO achievement_conditions
                    (achievement_id, condition_type, target_value, current_value, unit,
                     scope_rarity, target_time, target_date, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, achievementId);
            statement.setString(2, draft.type().name());
            statement.setInt(3, draft.targetValue());
            statement.setInt(4, currentValue);
            statement.setString(5, draft.unit());
            statement.setString(6, draft.rarityScope() == null ? null : draft.rarityScope().name());
            statement.setString(7, draft.targetTime() == null ? null : draft.targetTime().toString());
            statement.setString(8, draft.targetDate() == null ? null : draft.targetDate().toString());
            statement.setString(9, now.toString());
            statement.setString(10, now.toString());
            statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("创建自动条件失败", error);
        }
    }

    public int updateDefinition(long achievementId, ConditionDraft draft, int currentValue, Instant now) {
        String sql = """
                UPDATE achievement_conditions
                SET condition_type = ?, target_value = ?, current_value = ?, unit = ?,
                    scope_rarity = ?, target_time = ?, target_date = ?, updated_at = ?
                WHERE achievement_id = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, draft.type().name());
            statement.setInt(2, draft.targetValue());
            statement.setInt(3, currentValue);
            statement.setString(4, draft.unit());
            statement.setString(5, draft.rarityScope() == null ? null : draft.rarityScope().name());
            statement.setString(6, draft.targetTime() == null ? null : draft.targetTime().toString());
            statement.setString(7, draft.targetDate() == null ? null : draft.targetDate().toString());
            statement.setString(8, now.toString());
            statement.setLong(9, achievementId);
            return statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("更新自动条件失败", error);
        }
    }

    public int updateCurrent(long achievementId, int currentValue, Instant now) {
        String sql = """
                UPDATE achievement_conditions
                SET current_value = ?, updated_at = ?
                WHERE achievement_id = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, currentValue);
            statement.setString(2, now.toString());
            statement.setLong(3, achievementId);
            return statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("更新进度失败", error);
        }
    }

    public int delete(long achievementId) {
        String sql = "DELETE FROM achievement_conditions WHERE achievement_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, achievementId);
            return statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("删除自动条件失败", error);
        }
    }

    static AchievementCondition read(ResultSet rows) throws SQLException {
        String rarityScope = rows.getString("scope_rarity");
        String targetDate = rows.getString("target_date");
        return new AchievementCondition(
                ConditionType.fromDatabase(rows.getString("condition_type")),
                rows.getInt("target_value"),
                rows.getInt("current_value"),
                rows.getString("unit"),
                rarityScope == null ? null : Rarity.fromDatabase(rarityScope),
                targetDate == null ? null : java.time.LocalDate.parse(targetDate),
                rows.getString("target_time") == null ? null : java.time.LocalTime.parse(rows.getString("target_time"))
        );
    }
}
