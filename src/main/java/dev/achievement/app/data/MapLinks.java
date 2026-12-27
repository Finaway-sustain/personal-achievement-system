package dev.achievement.app.data;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

public record MapLinks(Database database) {
    public Map<Long, Long> read() {
        Map<Long, Long> links = new HashMap<>();
        try (var s = database.connection().createStatement();
             var rows = s.executeQuery("SELECT child,parent FROM map_links")) {
            while (rows.next()) links.put(rows.getLong(1), rows.getLong(2));
            return links;
        } catch (SQLException e) {
            throw new DataAccessException("读取成就连线失败", e);
        }
    }

    public record Position(double x, double y) {}

    public Map<Long, Position> positions() {
        var result = new HashMap<Long, Position>();
        try (var s = database.connection().createStatement();
             var rows = s.executeQuery("SELECT achievement_id,x,y FROM map_positions")) {
            while (rows.next()) result.put(rows.getLong(1), new Position(rows.getDouble(2), rows.getDouble(3)));
            return result;
        } catch (SQLException e) { throw new DataAccessException("读取图标位置失败", e); }
    }

    public void position(long id, Position point) {
        String sql = point == null ? "DELETE FROM map_positions WHERE achievement_id=?" :
                "INSERT INTO map_positions VALUES(?,?,?) ON CONFLICT(achievement_id) DO UPDATE SET x=excluded.x,y=excluded.y";
        try (var s = database.connection().prepareStatement(sql)) {
            s.setLong(1,id);
            if (point != null) {
                if (!Double.isFinite(point.x()) || !Double.isFinite(point.y())) throw new IllegalArgumentException("图标坐标无效");
                s.setDouble(2,point.x()); s.setDouble(3,point.y());
            }
            s.executeUpdate();
        } catch (SQLException e) { throw new DataAccessException("保存图标位置失败", e); }
    }

    public void set(long child, Long parent) {
        database.inTransaction(() -> {
            var links = read();
            var seen = new java.util.HashSet<Long>();
            for (Long id = parent; id != null; id = links.get(id)) {
                if (id == child || !seen.add(id)) throw new IllegalArgumentException("前序关系不能形成循环");
            }
            String sql = parent == null ? "DELETE FROM map_links WHERE child=?" :
                    "INSERT INTO map_links(child,parent) VALUES(?,?) ON CONFLICT(child) DO UPDATE SET parent=excluded.parent";
            try (var s = database.connection().prepareStatement(sql)) {
                s.setLong(1, child);
                if (parent != null) s.setLong(2, parent);
                s.executeUpdate();
            } catch (SQLException e) {
                throw new DataAccessException("保存成就连线失败", e);
            }
        });
    }
}
