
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

        String sql = """
                SELECT shop_name, business_type,
                       address_line1, address_line2,
                       city, state, pin_code,
                       phone, email, gstin,
                       state_code, footer_message
                FROM shop_profile
                WHERE id = 1
                """;

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            if (rs.next()) {
                return new ShopProfile(
                        rs.getString("shop_name"),
                        rs.getString("address_line1"),
                        rs.getString("address_line2"),
                        rs.getString("city"),
                        rs.getString("state"),
                        rs.getString("pin_code"),
                        rs.getString("phone"),
                        rs.getString("email"),
                        rs.getString("gstin"),
                        rs.getString("state_code"),
                        rs.getString("footer_message"),
                        safeBusinessType(rs.getString("business_type"))
                );
            }

            return ShopProfile.empty();

        } catch (SQLException ex) {
            throw new RuntimeException("Could not load shop details", ex);
        }
    }

    public void save(ShopProfile p) {

        String sql = """
                INSERT INTO shop_profile(
                    id, shop_name, business_type,
                    address_line1, address_line2,
                    city, state, pin_code,
                    phone, email, gstin,
                    state_code, footer_message, updated_at
                )
                VALUES(1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)

                ON DUPLICATE KEY UPDATE
                    shop_name = VALUES(shop_name),
                    business_type = VALUES(business_type),
                    address_line1 = VALUES(address_line1),
                    address_line2 = VALUES(address_line2),
                    city = VALUES(city),
                    state = VALUES(state),
                    pin_code = VALUES(pin_code),
                    phone = VALUES(phone),
                    email = VALUES(email),
                    gstin = VALUES(gstin),
                    state_code = VALUES(state_code),
                    footer_message = VALUES(footer_message),
                    updated_at = VALUES(updated_at)
                """;

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, clean(p.shopName()));
            ps.setString(2, safeBusinessType(p.businessType()));
            ps.setString(3, clean(p.addressLine1()));
            ps.setString(4, clean(p.addressLine2()));
            ps.setString(5, clean(p.city()));
            ps.setString(6, clean(p.state()));
            ps.setString(7, clean(p.pinCode()));
            ps.setString(8, clean(p.phone()));
            ps.setString(9, clean(p.email()));
            ps.setString(10, clean(p.gstin()).toUpperCase());
            ps.setString(11, clean(p.stateCode()));
            ps.setString(12, clean(p.footerMessage()));
            ps.setLong(13, System.currentTimeMillis());

            ps.executeUpdate();

        } catch (SQLException ex) {
            throw new RuntimeException("Could not save shop details", ex);
        }
    }

    private String safeBusinessType(String type) {

        if (type == null) {
            return "GENERAL_RETAIL";
        }

        return switch (type.trim().toUpperCase()) {
            case "TEXTILES" -> "TEXTILES";
            case "MEDICAL" -> "MEDICAL";
            case "HARDWARE" -> "HARDWARE";
            case "DEPARTMENTAL" -> "DEPARTMENTAL";
            case "GENERAL_RETAIL" -> "GENERAL_RETAIL";
            default -> "GENERAL_RETAIL";
        };
    }

    private String clean(String s) {
        return s == null ? "" : s.trim();
    }
}
