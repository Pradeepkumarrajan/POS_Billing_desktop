package com.pos.dao;

import com.pos.db.Database;
import java.sql.*;
import java.util.*;

/** CRUD for the first set of inventory masters. Table names are strictly whitelisted. */
public class MasterDataDao {
    public enum Type {
        ITEM_GROUP("item_group", "Item Group", false),
        BRAND("brand", "Brand", false),
        SECTION("section", "Section", false),
        RACK("rack", "Rack", false),
        TAX("tax_master", "Tax", true);
        public final String table, label; public final boolean hasRate;
        Type(String table, String label, boolean hasRate) { this.table=table; this.label=label; this.hasRate=hasRate; }
    }
    public record Entry(String id, String code, String name, String rate) {}

    public List<Entry> list(Type type) {
        String sql = type.hasRate
                ? "SELECT id,code,name,rate FROM " + type.table + " WHERE active=1 ORDER BY name"
                : "SELECT id,code,name,'0' AS rate FROM " + type.table + " WHERE active=1 ORDER BY name";
        List<Entry> rows = new ArrayList<>();
        try (Connection c=Database.get(); Statement st=c.createStatement(); ResultSet rs=st.executeQuery(sql)) {
            while(rs.next()) rows.add(new Entry(rs.getString("id"), rs.getString("code"), rs.getString("name"), rs.getString("rate")));
            return rows;
        } catch(SQLException e) { throw new RuntimeException("Unable to load " + type.label, e); }
    }

    public void add(Type type, String code, String name, String rate) throws SQLException {
        String sql = type.hasRate
                ? "INSERT INTO " + type.table + "(id,code,name,rate,created_at) VALUES(?,?,?,?,?)"
                : "INSERT INTO " + type.table + "(id,code,name,created_at) VALUES(?,?,?,?)";
        try(Connection c=Database.get(); PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, code.isBlank()?null:code.trim());
            ps.setString(3, name.trim());
            if(type.hasRate) { ps.setString(4, rate.trim()); ps.setLong(5,System.currentTimeMillis()); }
            else ps.setLong(4,System.currentTimeMillis());
            ps.executeUpdate();
        }
    }

    public void deactivate(Type type, String id) throws SQLException {
        try(Connection c=Database.get(); PreparedStatement ps=c.prepareStatement("UPDATE " + type.table + " SET active=0 WHERE id=?")) {
            ps.setString(1,id); ps.executeUpdate();
        }
    }
}
