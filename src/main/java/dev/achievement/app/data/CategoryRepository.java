package dev.achievement.app.data;

import dev.achievement.app.domain.Category;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class CategoryRepository {
    private final Connection connection;

    public CategoryRepository(Database database) {
        this.connection = database.connection();
    }

    public List<Category> findAll() {
        String sql = """
                SELECT id, name, description, system, builtin, sort_order, created_at, updated_at
                FROM categories
                ORDER BY system, sort_order, id
                """;
        List<Category> categories = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                categories.add(map(rows));
            }
            return categories;
        } catch (SQLException error) {
            throw new DataAccessException("读取分类失败", error);
        }
    }

    public Optional<Category> findById(long id) {
        String sql = """
                SELECT id, name, description, system, builtin, sort_order, created_at, updated_at
                FROM categories WHERE id = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(map(rows)) : Optional.empty();
            }
        } catch (SQLException error) {
            throw new DataAccessException("读取分类失败", error);
        }
    }

    public Optional<Category> findSystemFallback() {
        String sql = """
                SELECT id, name, description, system, builtin, sort_order, created_at, updated_at
                FROM categories WHERE system = 1 ORDER BY sort_order, id LIMIT 1
                """;
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            return rows.next() ? Optional.of(map(rows)) : Optional.empty();
        } catch (SQLException error) {
            throw new DataAccessException("读取未分类分类失败", error);
        }
    }

    public boolean existsByName(String name) {
        return existsByNameExcept(name, -1);
    }

    public boolean existsByNameExcept(String name, long excludedId) {
        String sql = "SELECT 1 FROM categories WHERE name = ? AND id <> ? LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);
            statement.setLong(2, excludedId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        } catch (SQLException error) {
            throw new DataAccessException("检查分类名称失败", error);
        }
    }

    public int nextSortOrder() {
        String sql = "SELECT COALESCE(MAX(sort_order), 0) FROM categories WHERE system = 0";
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            return rows.next() ? rows.getInt(1) + 10 : 10;
        } catch (SQLException error) {
            throw new DataAccessException("计算分类顺序失败", error);
        }
    }

    public long insert(String name, String description, int sortOrder, Instant now) {
        String sql = """
                INSERT INTO categories
                    (name, description, system, builtin, sort_order, created_at, updated_at)
                VALUES (?, ?, 0, 0, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, name);
            statement.setString(2, description);
            statement.setInt(3, sortOrder);
            statement.setString(4, now.toString());
            statement.setString(5, now.toString());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
                throw new DataAccessException("创建分类后没有取得编号");
            }
        } catch (SQLException error) {
            throw new DataAccessException("创建分类失败", error);
        }
    }

    public int update(long id, String name, String description, Instant now) {
        String sql = "UPDATE categories SET name = ?, description = ?, updated_at = ? WHERE id = ? AND system = 0";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);
            statement.setString(2, description);
            statement.setString(3, now.toString());
            statement.setLong(4, id);
            return statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("更新分类失败", error);
        }
    }

    public int delete(long id) {
        String sql = "DELETE FROM categories WHERE id = ? AND system = 0";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            return statement.executeUpdate();
        } catch (SQLException error) {
            throw new DataAccessException("删除分类失败", error);
        }
    }

    private static Category map(ResultSet rows) throws SQLException {
        return new Category(
                rows.getLong("id"),
                rows.getString("name"),
                rows.getString("description"),
                rows.getInt("system") == 1,
                rows.getInt("builtin") == 1,
                rows.getInt("sort_order"),
                Instant.parse(rows.getString("created_at")),
                Instant.parse(rows.getString("updated_at"))
        );
    }
}
