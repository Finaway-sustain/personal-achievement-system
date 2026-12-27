package dev.achievement.app.data;

import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.io.IOException;

/** Versioned UTF-8 interchange. Only these explicit columns can cross the file boundary. */
public record JsonTransfer(Database database) {
    private record Section(String table, String fields, String source) {}
    private static final List<Section> SECTIONS = List.of(
        new Section("categories","id name description system builtin sort_order created_at updated_at","categories"),
        new Section("achievements","id uid category_id title description rarity hidden builtin created_at updated_at","achievements JOIN achievements_keys USING(id)"),
        new Section("achievement_conditions","achievement_id condition_type target_value current_value unit scope_rarity target_date target_time created_at updated_at","achievement_conditions"),
        new Section("completions","achievement_id completed_at trigger_type","completions"),
        new Section("condition_progress_history","id uid achievement_id before_value after_value completed recorded_at","condition_progress_history JOIN condition_progress_history_keys USING(id)"),
        new Section("map_links","child parent","map_links"),
        new Section("map_positions","achievement_id x y","map_positions"),
        new Section("achievement_icons","achievement_id icon","achievement_icons"));

    public void exportFile(Path file) {
        if (!file.toString().toLowerCase(Locale.ROOT).endsWith(".json")) throw new IllegalArgumentException("请选择 JSON 文件");
        var parts = new ArrayList<String>();
        database.inTransaction(() -> {
            try (var s = database.connection().createStatement()) {
                for (var section : SECTIONS) {
                    var columns = new StringJoiner(",");
                    for (String name : section.fields.split(" ")) columns.add("'"+name+"',"+name);
                    try (var r = s.executeQuery("SELECT json_group_array(json_object("+columns+") ORDER BY 1) FROM "+section.source)) {
                        r.next();
                        parts.add("\""+section.table+"\":"+r.getString(1));
                    }
                }
            } catch (SQLException ex) { throw failure(ex); }
        });
        try {
            Path temp = Files.createTempFile(file.toAbsolutePath().getParent(),"achievement-",".tmp");
            try {
                Files.writeString(temp,"{\"format\":\"personal-achievements\",\"version\":1,\n"+String.join(",\n",parts)+"\n}");
                Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temp); }
        } catch (IOException ex) { throw failure(ex); }
    }

    private static IllegalArgumentException failure(Exception ex) {
        return new IllegalArgumentException("JSON 交换失败："+ex.getMessage(),ex);
    }

    private int update(String sql,Object... args) throws SQLException {
        try(var p=database.connection().prepareStatement(sql)) {
            for(int i=0;i<args.length;i++) p.setObject(i+1,args[i]);
            return p.executeUpdate();
        }
    }
    private long number(String sql,Object... args) throws SQLException {
        try(var p=database.connection().prepareStatement(sql)) {
            for(int i=0;i<args.length;i++) p.setObject(i+1,args[i]);
            try(var r=p.executeQuery()) { return r.next()?r.getLong(1):0; }
        }
    }

    /** Caller owns the transaction so generated completions can be resolved before commit. */
    public int merge(String json) {
        try {
            if(database.connection().getAutoCommit()) throw new IllegalStateException("合并需要事务");
            if(number("SELECT json_valid(?)",json)!=1 || number("SELECT (?->>'format')='personal-achievements' AND (?->>'version')=1",json,json)!=1)
                throw new IllegalArgumentException("文件格式或版本不受支持");
            var categories=new HashMap<Long,Long>();
            var achievements=new HashMap<Long,Long>();
            var newIds=new HashSet<Long>();
            var links=new MapLinks(database).read();
            for(var section:SECTIONS) {
                if(section.table.equals("achievement_icons") && number("SELECT json_type(?,'$.achievement_icons') IS NULL",json)==1) continue;
                if(section.table.equals("map_positions") && number("SELECT json_type(?,'$.map_positions') IS NULL",json)==1) continue;
                if(number("SELECT json_type(?,?)='array'",json,"$."+section.table)!=1) throw new IllegalArgumentException("缺少数据表 "+section.table);
                String fields=section.fields;
                var projections=new StringJoiner(",");
                for(String col:fields.split(" ")) projections.add("value->>'"+col+"' AS "+col);
                try(var q=database.connection().prepareStatement("SELECT "+projections+" FROM json_each(?,?) ORDER BY key")) {
                    q.setString(1,json); q.setString(2,"$."+section.table);
                    try(var r=q.executeQuery()) {
                        var seen=new HashSet<Object>();
                        while(r.next()) {
                            if(!seen.add(r.getObject(1))) throw new IllegalArgumentException("文件包含重复记录");
                            for(String col:fields.split(" ")) {
                                if(col.endsWith("_at")) Instant.parse(r.getString(col));
                            }
                            switch(section.table) {
                                case "categories" -> {
                                    String name=r.getString("name");
                                    if(name==null || name.isBlank() || name.length()>40) throw new IllegalArgumentException("分类名称无效");
                                    long id=r.getInt("system")==1?number("SELECT id FROM categories WHERE system=1"):number("SELECT id FROM categories WHERE name=?",name);
                                    if(id==0) id=insert(section,r,Map.of(),Set.of("id"));
                                    categories.put(r.getLong("id"),id);
                                }
                                case "achievements" -> {
                                    String uid=identity(r);
                                    long id=number("SELECT id FROM achievements_keys WHERE uid=?",uid);
                                    long category=reference(categories,r,"category_id");
                                    if(r.getString("title")==null || r.getString("title").isBlank()) throw new IllegalArgumentException("成就名称为空");
                                    if(id==0) {
                                        id=insert(section,r,Map.of("category_id",category),Set.of("id","uid"));
                                        update("UPDATE achievements_keys SET uid=? WHERE id=?",uid,id);
                                        newIds.add(id);
                                    }
                                    if(achievements.containsValue(id)) throw new IllegalArgumentException("重复成就标识");
                                    achievements.put(r.getLong("id"),id);
                                }
                                case "achievement_conditions" -> {
                                    long id=reference(achievements,r,"achievement_id");
                                    if(r.getString("target_date")!=null) LocalDate.parse(r.getString("target_date"));
                                    if(r.getString("target_time")!=null) LocalTime.parse(r.getString("target_time"));
                                    if(newIds.contains(id)) insert(section,r,Map.of("achievement_id",id),Set.of());
                                    else if("COUNTER".equals(r.getString("condition_type"))) {
                                        update("""
                                            UPDATE achievement_conditions SET current_value=?,updated_at=?
                                            WHERE achievement_id=? AND condition_type='COUNTER' AND updated_at<?
                                            AND target_value=? AND NOT EXISTS(SELECT 1 FROM completions WHERE achievement_id=?)
                                            """,r.getInt("current_value"),r.getString("updated_at"),id,r.getString("updated_at"),r.getInt("target_value"),id);
                                    }
                                }
                                case "completions" -> {
                                    long id=reference(achievements,r,"achievement_id");
                                    if(number("SELECT count(*) FROM completions WHERE achievement_id=?",id)==0)
                                        insert(section,r,Map.of("achievement_id",id),Set.of());
                                }
                                case "condition_progress_history" -> {
                                    long id=reference(achievements,r,"achievement_id");
                                    String uid=identity(r);
                                    if(number("SELECT count(*) FROM achievement_conditions WHERE achievement_id=? AND condition_type='COUNTER'",id)==1
                                        && number("SELECT id FROM condition_progress_history_keys WHERE uid=?",uid)==0) {
                                        long history=insert(section,r,Map.of("achievement_id",id),Set.of("id","uid"));
                                        update("UPDATE condition_progress_history_keys SET uid=? WHERE id=?",uid,history);
                                    }
                                }
                                case "achievement_icons" -> {
                                    long id=reference(achievements,r,"achievement_id");
                                    String icon=r.getString("icon");
                                    dev.achievement.app.domain.AchievementIcon.validate(icon);
                                    if (icon==null || icon.isEmpty()) throw new IllegalArgumentException("图标为空");
                                    update("INSERT INTO achievement_icons VALUES(?,?) ON CONFLICT(achievement_id) DO NOTHING",id,icon);
                                }
                                case "map_positions" -> {
                                    long id=reference(achievements,r,"achievement_id");
                                    if (!(r.getObject("x") instanceof Number x) || !(r.getObject("y") instanceof Number y)
                                            || !Double.isFinite(x.doubleValue()) || !Double.isFinite(y.doubleValue()))
                                        throw new IllegalArgumentException("无效的图标位置");
                                    update("INSERT INTO map_positions VALUES(?,?,?) ON CONFLICT(achievement_id) DO NOTHING",
                                            id,x.doubleValue(),y.doubleValue());
                                }
                                case "map_links" -> {
                                    long child=reference(achievements,r,"child"), parent=reference(achievements,r,"parent");
                                    if(!links.containsKey(child)) {
                                        for(Long p=parent;p!=null;p=links.get(p)) if(p==child) throw new IllegalArgumentException("前序连线形成循环");
                                        update("INSERT INTO map_links(child,parent) VALUES(?,?)",child,parent);
                                        links.put(child,parent);
                                    }
                                }
                            }
                        }
                    }
                }
            }
            return newIds.size();
        } catch(SQLException ex) { throw failure(ex); }
    }
    private static String identity(ResultSet r) throws SQLException {
        String uid=r.getString("uid");
        if(uid==null || !uid.matches("[a-f0-9]{32}|builtin-[12]")) throw new IllegalArgumentException("无效的记录标识");
        return uid;
    }
    private static long reference(Map<Long,Long> ids,ResultSet r,String field) throws SQLException {
        Long id=ids.get(r.getLong(field));
        if(id==null) throw new IllegalArgumentException("找不到引用的记录："+field);
        return id;
    }
    private long insert(Section section,ResultSet r,Map<String,Long> overrides,Set<String> skip) throws SQLException {
        var cols=new ArrayList<String>();
        var args=new ArrayList<Object>();
        for(String col:section.fields.split(" ")) if(!skip.contains(col)) {
            cols.add(col);
            args.add(overrides.containsKey(col)?overrides.get(col):r.getObject(col));
        }
        update("INSERT INTO "+section.table+"("+String.join(",",cols)+") VALUES("+String.join(",",Collections.nCopies(cols.size(),"?"))+")",args.toArray());
        return number("SELECT last_insert_rowid()");
    }
}
