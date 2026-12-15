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
        // same name was deactivated earlier: bring it back instead of failing as duplicate
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT id FROM " + type.table + " WHERE name=? AND active=0")) {
            ps.setString(1, name.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) { update(type, rs.getString(1), code, name, rate); return; }
            }
        }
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

    public void update(Type type, String id, String code, String name, String rate) throws SQLException {
        String sql = "UPDATE " + type.table + " SET code=?, name=?, active=1"
                + (type.hasRate ? ", rate=?" : "") + " WHERE id=?";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            ps.setString(i++, code == null || code.isBlank() ? null : code.trim());
            ps.setString(i++, name.trim());
            if (type.hasRate) ps.setString(i++, rate.trim());
            ps.setString(i, id);
            ps.executeUpdate();
        }
    }

    /** ids in the order group, brand, section, rack (null = none). */
    public void assign(String productId, String[] ids) throws SQLException {
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE product SET group_id=?, brand_id=?, section_id=?, rack_id=? WHERE id=?")) {
            for (int i = 0; i < 4; i++) ps.setString(i + 1, ids[i]);
            ps.setString(5, productId);
            ps.executeUpdate();
        }
    }

    /** The saved group, brand, section, rack of a product, including deactivated ones. */
    public Entry[] linked(String productId) throws SQLException {
        Entry[] out = new Entry[4];
        String[] cols = {"group_id", "brand_id", "section_id", "rack_id"};
        try (Connection c = Database.get()) {
            for (int i = 0; i < 4; i++) {
                Type t = Type.values()[i];
                try (PreparedStatement ps = c.prepareStatement("SELECT m.id, m.code, m.name FROM product p JOIN "
                        + t.table + " m ON m.id = p." + cols[i] + " WHERE p.id=?")) {
                    ps.setString(1, productId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) out[i] = new Entry(rs.getString(1), rs.getString(2), rs.getString(3), "0");
                    }
                }
            }
        }
        return out;
    }

    public void deactivate(Type type, String id) throws SQLException {
        try(Connection c=Database.get(); PreparedStatement ps=c.prepareStatement("UPDATE " + type.table + " SET active=0 WHERE id=?")) {
            ps.setString(1,id); ps.executeUpdate();
        }
    }
}
