/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */

package com.pos.dao;

import com.pos.db.Database;
import com.pos.model.Ledger;
import com.pos.model.LedgerGroup;

import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class LedgerDao {

    // Load all active ledgers
    public List<Ledger> all() throws SQLException {
        return search("");
    }

    // Search ledgers by name, code, phone or GSTIN
    public List<Ledger> search(String keyword) throws SQLException {

        List<Ledger> list = new ArrayList<>();

        String sql = """
            SELECT l.*, g.name AS group_name
            FROM ledger_master l
            JOIN ledger_group g ON l.group_id = g.id
            WHERE l.active = 1
            AND (
                l.name LIKE ?
                OR l.ledger_code LIKE ?
                OR l.phone LIKE ?
                OR l.gstin LIKE ?
            )
            ORDER BY l.name
        """;

        String value = "%" + (keyword == null ? "" : keyword.trim()) + "%";

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql)) {

            for (int i = 1; i <= 4; i++) {
                ps.setString(i, value);
            }

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapLedger(rs));
                }
            }
        }

        return list;
    }
    
    // Find ledger group ID using group code
public String findGroupIdByCode(String groupCode) throws SQLException {
    String sql = """
        SELECT id
        FROM ledger_group
        WHERE code = ?
          AND active = 1
    """;

    try (Connection c = Database.get();
         PreparedStatement ps = c.prepareStatement(sql)) {

        ps.setString(1, groupCode);

        try (ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getString("id");
            }
        }
    }

    throw new SQLException("Ledger group not found: " + groupCode);
}
    
    
public List<Ledger> searchByGroupCode(
        String groupCode,
        String keyword
) throws SQLException {

    List<Ledger> list = new ArrayList<>();

    String sql = """
        SELECT l.*, g.name AS group_name
        FROM ledger_master l
        JOIN ledger_group g ON g.id = l.group_id
        WHERE l.active = 1
          AND g.active = 1
          AND g.code = ?
          AND (
              l.name LIKE ?
              OR l.ledger_code LIKE ?
              OR COALESCE(l.phone, '') LIKE ?
              OR COALESCE(l.gstin, '') LIKE ?
          )
        ORDER BY l.name
    """;

    String search = "%" +
        (keyword == null ? "" : keyword.trim()) +
        "%";

    try (Connection c = Database.get();
         PreparedStatement ps = c.prepareStatement(sql)) {

        ps.setString(1, groupCode);
        ps.setString(2, search);
        ps.setString(3, search);
        ps.setString(4, search);
        ps.setString(5, search);

        try (ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                list.add(mapLedger(rs));
            }
        }
    }

    return list;
}


    // Load active ledger groups
    public List<LedgerGroup> groups() throws SQLException {

        List<LedgerGroup> list = new ArrayList<>();

        String sql = """
            SELECT id, code, name, nature
            FROM ledger_group
            WHERE active = 1
            ORDER BY name
        """;

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                list.add(new LedgerGroup(
                    rs.getString("id"),
                    rs.getString("code"),
                    rs.getString("name"),
                    rs.getString("nature")
                ));
            }
        }

        return list;
    }

    // Insert new ledger
    public void insert(Ledger ledger) throws SQLException {

        validate(ledger);

        String sql = """
            INSERT INTO ledger_master (
                id, ledger_code, name, group_id,
                phone, email, address, gstin,
                opening_balance, balance_type,
                credit_limit, active, created_at, updated_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?)
        """;

        long now = System.currentTimeMillis();

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, ledger.getLedgerCode().trim());
            ps.setString(3, ledger.getName().trim());
            ps.setString(4, ledger.getGroupId());
            ps.setString(5, ledger.getPhone());
            ps.setString(6, ledger.getEmail());
            ps.setString(7, ledger.getAddress());
            ps.setString(8, ledger.getGstin());
            ps.setString(9, ledger.getOpeningBalance().toPlainString());
            ps.setString(10, ledger.getBalanceType());
            ps.setString(11, ledger.getCreditLimit().toPlainString());
            ps.setLong(12, now);
            ps.setLong(13, now);

            ps.executeUpdate();
        }
    }

    // Update existing ledger
    public void update(Ledger ledger) throws SQLException {

        validate(ledger);

        if (ledger.getId() == null || ledger.getId().isBlank()) {
            throw new IllegalArgumentException("Invalid ledger ID.");
        }

        String sql = """
            UPDATE ledger_master
            SET ledger_code = ?,
                name = ?,
                group_id = ?,
                phone = ?,
                email = ?,
                address = ?,
                gstin = ?,
                opening_balance = ?,
                balance_type = ?,
                credit_limit = ?,
                updated_at = ?
            WHERE id = ? AND active = 1
        """;

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, ledger.getLedgerCode().trim());
            ps.setString(2, ledger.getName().trim());
            ps.setString(3, ledger.getGroupId());
            ps.setString(4, ledger.getPhone());
            ps.setString(5, ledger.getEmail());
            ps.setString(6, ledger.getAddress());
            ps.setString(7, ledger.getGstin());
            ps.setString(8, ledger.getOpeningBalance().toPlainString());
            ps.setString(9, ledger.getBalanceType());
            ps.setString(10, ledger.getCreditLimit().toPlainString());
            ps.setLong(11, System.currentTimeMillis());
            ps.setString(12, ledger.getId());

            if (ps.executeUpdate() == 0) {
                throw new SQLException("Ledger not found or already inactive.");
            }
        }
    }

    // Soft delete: preserve historical records
    public void deactivate(String id) throws SQLException {

        String sql = """
            UPDATE ledger_master
            SET active = 0, updated_at = ?
            WHERE id = ? AND active = 1
        """;

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setLong(1, System.currentTimeMillis());
            ps.setString(2, id);

            if (ps.executeUpdate() == 0) {
                throw new SQLException("Ledger not found or already inactive.");
            }
        }
    }

    // Convert database row into Ledger object
    private Ledger mapLedger(ResultSet rs) throws SQLException {

        Ledger ledger = new Ledger();

        ledger.setId(rs.getString("id"));
        ledger.setLedgerCode(rs.getString("ledger_code"));
        ledger.setName(rs.getString("name"));
        ledger.setGroupId(rs.getString("group_id"));
        ledger.setGroupName(rs.getString("group_name"));
        ledger.setPhone(rs.getString("phone"));
        ledger.setEmail(rs.getString("email"));
        ledger.setAddress(rs.getString("address"));
        ledger.setGstin(rs.getString("gstin"));

        ledger.setOpeningBalance(
            new BigDecimal(rs.getString("opening_balance"))
        );

        ledger.setBalanceType(rs.getString("balance_type"));

        ledger.setCreditLimit(
            new BigDecimal(rs.getString("credit_limit"))
        );

        ledger.setActive(rs.getInt("active") == 1);

        return ledger;
    }

    private void validate(Ledger ledger) {

        if (ledger == null) {
            throw new IllegalArgumentException("Ledger details are required.");
        }

        if (ledger.getLedgerCode() == null
                || ledger.getLedgerCode().isBlank()) {
            throw new IllegalArgumentException("Ledger code is required.");
        }

        if (ledger.getName() == null || ledger.getName().isBlank()) {
            throw new IllegalArgumentException("Ledger name is required.");
        }

        if (ledger.getGroupId() == null || ledger.getGroupId().isBlank()) {
            throw new IllegalArgumentException("Please select a ledger group.");
        }

        if (ledger.getOpeningBalance() == null
                || ledger.getOpeningBalance().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Invalid opening balance.");
        }

        if (ledger.getCreditLimit() == null
                || ledger.getCreditLimit().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Invalid credit limit.");
        }

        if (!"DEBIT".equals(ledger.getBalanceType())
                && !"CREDIT".equals(ledger.getBalanceType())) {
            throw new IllegalArgumentException("Invalid balance type.");
        }
    }
}

