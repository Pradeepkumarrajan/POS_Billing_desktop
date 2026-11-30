package com.pos.dao;

import com.pos.db.Database;
import com.pos.model.ShopProfile;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Stores one editable business profile for the current POS database. */
public class ShopProfileDao {

    public ShopProfile get() {
        String sql = "SELECT shop_name,address_line1,address_line2,city,state,pin_code,phone,email,gstin,state_code,footer_message FROM shop_profile WHERE id=1";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return new ShopProfile(
                    rs.getString("shop_name"), rs.getString("address_line1"), rs.getString("address_line2"),
                    rs.getString("city"), rs.getString("state"), rs.getString("pin_code"),
                    rs.getString("phone"), rs.getString("email"), rs.getString("gstin"),
                    rs.getString("state_code"), rs.getString("footer_message"));
            return ShopProfile.empty();
        } catch (SQLException ex) {
            throw new RuntimeException("Could not load shop details", ex);
        }
    }

    public void save(ShopProfile p) {
        String sql = """
                INSERT INTO shop_profile(id,shop_name,address_line1,address_line2,city,state,pin_code,phone,email,gstin,state_code,footer_message,updated_at)
                VALUES(1,?,?,?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT(id) DO UPDATE SET
                shop_name=excluded.shop_name,address_line1=excluded.address_line1,address_line2=excluded.address_line2,
                city=excluded.city,state=excluded.state,pin_code=excluded.pin_code,phone=excluded.phone,email=excluded.email,
                gstin=excluded.gstin,state_code=excluded.state_code,footer_message=excluded.footer_message,updated_at=excluded.updated_at
                """;
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, clean(p.shopName())); ps.setString(2, clean(p.addressLine1()));
            ps.setString(3, clean(p.addressLine2())); ps.setString(4, clean(p.city()));
            ps.setString(5, clean(p.state())); ps.setString(6, clean(p.pinCode()));
            ps.setString(7, clean(p.phone())); ps.setString(8, clean(p.email()));
            ps.setString(9, clean(p.gstin()).toUpperCase()); ps.setString(10, clean(p.stateCode()));
            ps.setString(11, clean(p.footerMessage())); ps.setLong(12, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new RuntimeException("Could not save shop details", ex);
        }
    }

    private String clean(String s) { return s == null ? "" : s.trim(); }
}
