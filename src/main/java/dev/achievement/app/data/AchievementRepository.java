package dev.achievement.app.data;

import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.AchievementCondition;
import dev.achievement.app.domain.Completion;
import dev.achievement.app.domain.CompletionTrigger;
import dev.achievement.app.domain.Rarity;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class AchievementRepository {
    private static final String SELECT = """
            SELECT a.id, a.category_id, a.title, a.description, a.rarity, a.hidden, a.builtin,
                   a.created_at, a.updated_at, ai.icon,
                   c.completed_at, c.trigger_type,
                   ac.condition_type, ac.target_value, ac.current_value, ac.unit,
                   ac.scope_rarity, ac.target_time, ac.target_date
            FROM achievements a
            LEFT JOIN achievement_icons ai ON ai.achievement_id=a.id
            JOIN categories cat ON cat.id = a.category_id
            LEFT JOIN completions c ON c.achievement_id = a.id
            LEFT JOIN achievement_conditions ac ON ac.achievement_id = a.id
            """;

    private final Connection connection;

    public AchievementRepository(Database database) {
        this.connection = database.connection();
    }

    public List<Achievement> findAll() {
        String sql = SELECT + """
                ORDER BY cat.system, cat.sort_order, cat.id, a.id
                """;
        List<Achievement> achievements = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                achievements.add(map(rows));
            }
            return achievements;
        } catch (SQLException error) {
            throw new DataAccessException("读取成就失败", error);
        }
    }

    public Optional<Achievement> findById(long id) {
        String sql = SELECT + " WHERE a.id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(map(rows)) : Optional.empty();
            }
        } catch (SQLException error) {
            throw new DataAccessException("读取成就失败", error);
        }
    }

    public long insert(long categoryId, String title, String description, Rarity rarity,
                       boolean hidden, boolean builtin, Instant now) {
        String sql = """
                INSERT INTO achievements
                    (category_id, title, description, rarity, hidden, builtin, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, categoryId);
            statement.setString(2, title);
            statement.setString(3, description);
            statement.setString(4, rarity.name());
            statement.setInt(5, hidden ? 1 : 0);
            statement.setInt(6, builtin ? 1 : 0);
            statement.setString(7, now.toString());
            statement.setString(8, now.toString());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
                throw new DataAccessException("创建成就后没有取得编号");
            }
        } catch (SQLException error) {
            throw new DataAccessException("创建成就失败", error);
        }
    }

    public int update(long id, long categoryId, String title, String description, Rarity rarity,
                      boolean hidden, Instant now) {
        String sql = """
                UPDATE achievements
                SET category_id = ?, title = ?, description = ?, rarity = ?, hidden = ?, updated_at = ?
                WHERE id = ? AND builtin = 0
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, categoryId);
            statement.setString(2, title);
            statement.setString(3, description);
            statement.setString(4, rarity.name());
            statement.setInt(5, hidden ? 1 : 0);
            statement.setString(6, now.toString());
            statement.setLong(7, id);
            return statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("更新成就失败", error);
        }
    }

    public void setIcon(long id,String icon) {
        if (icon == null) return;
        String sql = icon.isEmpty() ? "DELETE FROM achievement_icons WHERE achievement_id=?" :
                "INSERT INTO achievement_icons VALUES(?,?) ON CONFLICT(achievement_id) DO UPDATE SET icon=excluded.icon";
        try (var s=connection.prepareStatement(sql)) {
            s.setLong(1,id);
            if (!icon.isEmpty()) s.setString(2,icon);
            s.executeUpdate();
        } catch (SQLException ex) { throw new DataAccessException("保存成就图标失败",ex); }
    }

    public int delete(long id) {
        String sql = "DELETE FROM achievements WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            return statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("删除成就失败", error);
        }
    }

    public int moveCategory(long fromCategoryId, long toCategoryId, Instant now) {
        String sql = "UPDATE achievements SET category_id = ?, updated_at = ? WHERE category_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, toCategoryId);
            statement.setString(2, now.toString());
            statement.setLong(3, fromCategoryId);
            return statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("移动分类下的成就失败", error);
        }
    }

    /**
     * Counts completed achievements other than the given one. Pass 0 when no
     * achievement exists yet, such as while previewing a new condition.
     */
    public int countCompletedExcluding(long excludedAchievementId) {
        return countCompletedExcluding(excludedAchievementId, null);
    }

    /**
     * Counts completed achievements other than the given one, optionally
     * restricted to one rarity. A null rarity means all achievements.
     */
    public int countCompletedExcluding(long excludedAchievementId, Rarity rarityScope) {
        String sql = """
                SELECT COUNT(*)
                FROM completions c
                JOIN achievements a ON a.id = c.achievement_id
                WHERE a.id <> ?
                """ + (rarityScope == null ? "" : " AND a.rarity = ?");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, excludedAchievementId);
            if (rarityScope != null) {
                statement.setString(2, rarityScope.name());
            }
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getInt(1) : 0;
            }
        } catch (SQLException error) {
            throw new DataAccessException("统计已解锁成就失败", error);
        }
    }

    public boolean insertCompletion(long achievementId, Instant now, CompletionTrigger trigger) {
        String sql = "INSERT INTO completions (achievement_id, completed_at, trigger_type) VALUES (?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, achievementId);
            statement.setString(2, now.toString());
            statement.setString(3, trigger.name());
            return statement.executeUpdate() == 1;
        } catch (SQLException error) {
            throw new DataAccessException("保存完成记录失败", error);
        }
    }

    private static Achievement map(ResultSet rows) throws SQLException {
        String completedAt = rows.getString("completed_at");
        Completion completion = null;
        if (completedAt != null) {
            completion = new Completion(
                    Instant.parse(completedAt),
                    CompletionTrigger.fromDatabase(rows.getString("trigger_type"))
            );
        }
        AchievementCondition condition = rows.getString("condition_type") == null
                ? null : ConditionRepository.read(rows);
        return new Achievement(
                rows.getLong("id"),
                rows.getLong("category_id"),
                rows.getString("title"),
                rows.getString("description"),
                Rarity.fromDatabase(rows.getString("rarity")),
                rows.getInt("hidden") == 1,
                rows.getInt("builtin") == 1,
                Instant.parse(rows.getString("created_at")),
                Instant.parse(rows.getString("updated_at")),
                completion,
                condition, rows.getString("icon")
        );
    }
}
