
package com.pos.dao;

import com.pos.db.Database;
import java.sql.*;
import java.util.*;

public class SupplierDao {

    public record Supplier(
            String id,
            String name,
            String phone,
            String email,
            String address,
            String gstin
    ) {
        @Override
        public String toString() {
            return name + (phone == null || phone.isBlank()
                    ? ""
                    : "  |  " + phone);
        }
    }

    // Load suppliers for Purchase Management
    public List<Supplier> all() {

        List<Supplier> out = new ArrayList<>();

        try {
            syncLedgerSuppliers();

            String sql = """
                SELECT id, name, phone, email, address, gstin
                FROM supplier
                WHERE active = 1
                ORDER BY name
            """;

            try (Connection c = Database.get();
                 Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery(sql)) {

                while (rs.next()) {
                    out.add(new Supplier(
                            rs.getString("id"),
                            rs.getString("name"),
                            rs.getString("phone"),
                            rs.getString("email"),
                            rs.getString("address"),
                            rs.getString("gstin")
                    ));
                }
            }

        } catch (SQLException e) {
            throw new RuntimeException(
                    "Unable to load suppliers",
                    e
            );
        }

        return out;
    }

    // Synchronize Sundry Creditors from Ledger Management
    private void syncLedgerSuppliers() throws SQLException {

        try (Connection c = Database.get()) {

            c.setAutoCommit(false);

            try {

                // Disable linked suppliers if their ledger is inactive
                try (PreparedStatement ps = c.prepareStatement("""
                    UPDATE supplier
                    SET active = 0
                    WHERE ledger_id IS NOT NULL
                """)) {
                    ps.executeUpdate();
                }

                String sql = """
                    SELECT
                        l.id,
                        l.name,
                        l.phone,
                        l.email,
                        l.address,
                        l.gstin
                    FROM ledger_master l
                    JOIN ledger_group g
                        ON g.id = l.group_id
                    WHERE l.active = 1
                      AND g.active = 1
                      AND g.code = 'CREDITORS'
                    ORDER BY l.name
                """;

                try (Statement st = c.createStatement();
                     ResultSet rs = st.executeQuery(sql)) {

                    while (rs.next()) {

                        String ledgerId = rs.getString("id");

                        String supplierId = null;

                        // Check whether this ledger is already linked
                        try (PreparedStatement find = c.prepareStatement("""
                            SELECT id
                            FROM supplier
                            WHERE ledger_id = ?
                        """)) {

                            find.setString(1, ledgerId);

                            try (ResultSet existing = find.executeQuery()) {
                                if (existing.next()) {
                                    supplierId = existing.getString("id");
                                }
                            }
                        }

                        if (supplierId == null) {

                            // Create compatibility record for old PO/GRN tables
                            try (PreparedStatement insert = c.prepareStatement("""
                                INSERT INTO supplier (
                                    id,
                                    name,
                                    phone,
                                    email,
                                    address,
                                    gstin,
                                    active,
                                    created_at,
                                    ledger_id
                                )
                                VALUES (?, ?, ?, ?, ?, ?, 1, ?, ?)
                            """)) {

                                insert.setString(
                                        1,
                                        UUID.randomUUID().toString()
                                );
                                insert.setString(2, rs.getString("name"));
                                insert.setString(3, rs.getString("phone"));
                                insert.setString(4, rs.getString("email"));
                                insert.setString(5, rs.getString("address"));
                                insert.setString(6, rs.getString("gstin"));
                                insert.setLong(7, System.currentTimeMillis());
                                insert.setString(8, ledgerId);

                                insert.executeUpdate();
                            }

                        } else {

                            // Update existing linked supplier
                            try (PreparedStatement update = c.prepareStatement("""
                                UPDATE supplier
                                SET name = ?,
                                    phone = ?,
                                    email = ?,
                                    address = ?,
                                    gstin = ?,
                                    active = 1
                                WHERE id = ?
                            """)) {

                                update.setString(1, rs.getString("name"));
                                update.setString(2, rs.getString("phone"));
                                update.setString(3, rs.getString("email"));
                                update.setString(4, rs.getString("address"));
                                update.setString(5, rs.getString("gstin"));
                                update.setString(6, supplierId);

                                update.executeUpdate();
                            }
                        }
                    }
                }

                c.commit();

            } catch (SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    // Legacy supplier insertion retained for backward compatibility
    public void insert(
            String name,
            String phone,
            String email,
            String address,
            String gstin
    ) throws SQLException {

        String sql = """
            INSERT INTO supplier (
                id, name, phone, email,
                address, gstin, created_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """;

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, name.trim());
            ps.setString(3, blankNull(phone));
            ps.setString(4, blankNull(email));
            ps.setString(5, blankNull(address));
            ps.setString(6, blankNull(gstin));
            ps.setLong(7, System.currentTimeMillis());

            ps.executeUpdate();
        }
    }

    private String blankNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
