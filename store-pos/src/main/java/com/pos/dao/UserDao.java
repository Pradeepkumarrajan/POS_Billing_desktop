package com.pos.dao;

import com.pos.db.Database;
import com.pos.security.PasswordUtil;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** MySQL-backed authentication and user administration. */
public class UserDao {
    public record AuthUser(String id, String username, String fullName, String role) {}
    public record UserRecord(String id, String username, String fullName, String role,
                             boolean active, long createdAt) {}

    public void initializeUsers() {
        String create = """
            CREATE TABLE IF NOT EXISTS app_user (
              id VARCHAR(64) NOT NULL PRIMARY KEY,
              username VARCHAR(100) NOT NULL UNIQUE,
              full_name VARCHAR(150) NOT NULL,
              password_salt VARCHAR(255) NOT NULL,
              password_hash VARCHAR(255) NOT NULL,
              role VARCHAR(20) NOT NULL CHECK(role IN ('ADMIN','CASHIER')),
              active TINYINT NOT NULL DEFAULT 1,
              created_at BIGINT NOT NULL
            )""" + Database.TABLE_OPTS;
        try (Connection c = Database.get(); Statement s = c.createStatement()) {
            s.execute(create);
            try (ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM app_user")) {
                if (rs.next() && rs.getInt(1) == 0) createDefaultAdmin(c);
            }
        } catch (SQLException ex) {
            throw new RuntimeException("Could not initialize users", ex);
        }
    }

    private void createDefaultAdmin(Connection c) throws SQLException {
        PasswordUtil.PasswordHash password = PasswordUtil.hash("Admin@123".toCharArray());
        String sql = "INSERT INTO app_user(id,username,full_name,password_salt,password_hash,role,created_at) VALUES(?,?,?,?,?,'ADMIN',?)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, UUID.randomUUID().toString()); ps.setString(2, "admin");
            ps.setString(3, "System Administrator"); ps.setString(4, password.salt());
            ps.setString(5, password.hash()); ps.setLong(6, System.currentTimeMillis()); ps.executeUpdate();
        }
    }

    public Optional<AuthUser> authenticate(String username, char[] password) {
        String sql = "SELECT id,username,full_name,password_salt,password_hash,role FROM app_user WHERE username=? AND active=1";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                if (!PasswordUtil.verify(password, rs.getString("password_salt"), rs.getString("password_hash"))) return Optional.empty();
                return Optional.of(new AuthUser(rs.getString("id"), rs.getString("username"), rs.getString("full_name"), rs.getString("role")));
            }
        } catch (SQLException ex) {
            throw new RuntimeException("Login failed because the user database could not be read", ex);
        }
    }

    public List<UserRecord> findAll() throws SQLException {
        List<UserRecord> users = new ArrayList<>();
        String sql = "SELECT id,username,full_name,role,active,created_at FROM app_user ORDER BY CASE role WHEN 'ADMIN' THEN 0 ELSE 1 END, username";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) users.add(new UserRecord(rs.getString("id"), rs.getString("username"),
                    rs.getString("full_name"), rs.getString("role"), rs.getInt("active") == 1, rs.getLong("created_at")));
        }
        return users;
    }

    public void createUser(String username, String fullName, char[] password, String role) throws SQLException {
        validateUser(username, fullName, password, role);
        PasswordUtil.PasswordHash h = PasswordUtil.hash(password);
        String sql = "INSERT INTO app_user(id,username,full_name,password_salt,password_hash,role,created_at) VALUES(?,?,?,?,?,?,?)";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, UUID.randomUUID().toString()); ps.setString(2, username.trim());
            ps.setString(3, fullName.trim()); ps.setString(4, h.salt()); ps.setString(5, h.hash());
            ps.setString(6, role); ps.setLong(7, System.currentTimeMillis()); ps.executeUpdate();
        }
    }

    public void updateUser(String id, String fullName, String role) throws SQLException {
        if (fullName == null || fullName.isBlank()) throw new IllegalArgumentException("Full name is required");
        validateRole(role);
        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                UserRecord old = findById(c, id);
                if (old == null) throw new IllegalArgumentException("User not found");
                if (old.active() && "ADMIN".equals(old.role()) && !"ADMIN".equals(role)) ensureAnotherActiveAdmin(c, id);
                try (PreparedStatement ps = c.prepareStatement("UPDATE app_user SET full_name=?, role=? WHERE id=?")) {
                    ps.setString(1, fullName.trim()); ps.setString(2, role); ps.setString(3, id);
                    if (ps.executeUpdate() != 1) throw new SQLException("User update failed");
                }
                c.commit();
            } catch (Exception ex) { c.rollback(); if (ex instanceof SQLException se) throw se; if (ex instanceof RuntimeException re) throw re; throw new SQLException(ex); }
        }
    }

    public void setActive(String id, boolean active, String currentUserId) throws SQLException {
        if (!active && id.equals(currentUserId)) throw new IllegalArgumentException("You cannot deactivate your own account while logged in");
        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                UserRecord old = findById(c, id);
                if (old == null) throw new IllegalArgumentException("User not found");
                if (!active && old.active() && "ADMIN".equals(old.role())) ensureAnotherActiveAdmin(c, id);
                try (PreparedStatement ps = c.prepareStatement("UPDATE app_user SET active=? WHERE id=?")) {
                    ps.setInt(1, active ? 1 : 0); ps.setString(2, id);
                    if (ps.executeUpdate() != 1) throw new SQLException("User status update failed");
                }
                c.commit();
            } catch (Exception ex) { c.rollback(); if (ex instanceof SQLException se) throw se; if (ex instanceof RuntimeException re) throw re; throw new SQLException(ex); }
        }
    }

    public void resetPassword(String id, char[] newPassword) throws SQLException {
        if (newPassword == null || newPassword.length < 8) throw new IllegalArgumentException("Password must contain at least 8 characters");
        PasswordUtil.PasswordHash h = PasswordUtil.hash(newPassword);
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement("UPDATE app_user SET password_salt=?, password_hash=? WHERE id=?")) {
            ps.setString(1, h.salt()); ps.setString(2, h.hash()); ps.setString(3, id);
            if (ps.executeUpdate() != 1) throw new IllegalArgumentException("User not found");
        }
    }

    private static void validateUser(String username, String fullName, char[] password, String role) {
        if (username == null || username.isBlank() || fullName == null || fullName.isBlank())
            throw new IllegalArgumentException("Username and full name are required");
        if (username.trim().length() < 3) throw new IllegalArgumentException("Username must contain at least 3 characters");
        if (password == null || password.length < 8) throw new IllegalArgumentException("Password must contain at least 8 characters");
        validateRole(role);
    }
    private static void validateRole(String role) {
        if (!"ADMIN".equals(role) && !"CASHIER".equals(role)) throw new IllegalArgumentException("Select a valid role");
    }
    private static UserRecord findById(Connection c, String id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id,username,full_name,role,active,created_at FROM app_user WHERE id=?")) {
            ps.setString(1, id); try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new UserRecord(rs.getString("id"), rs.getString("username"), rs.getString("full_name"),
                        rs.getString("role"), rs.getInt("active") == 1, rs.getLong("created_at"));
            }
        }
    }
    private static void ensureAnotherActiveAdmin(Connection c, String excludedId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM app_user WHERE role='ADMIN' AND active=1 AND id<>?")) {
            ps.setString(1, excludedId); try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(1) == 0) throw new IllegalArgumentException("At least one active administrator must remain");
            }
        }
    }
}
