package com.pos.dao;

import com.pos.db.Database;
import com.pos.security.Permission;

import java.sql.*;
import java.util.EnumSet;
import java.util.Set;

/** Stores which permissions each user has. A user with no saved row gets the Cashier preset. */
public class PermissionDao {

    private static final String INIT = "_INIT";   // marks "admin has saved this user's access"
    private static volatile boolean ready;

    public PermissionDao() {
        ensureSchema();
    }

    public static void ensureSchema() {
        if (ready) return;
        synchronized (PermissionDao.class) {
            if (ready) return;
            try (Connection c = Database.get(); Statement s = c.createStatement()) {
                s.execute("CREATE TABLE IF NOT EXISTS user_permission("
                        + "user_id VARCHAR(64) NOT NULL, code VARCHAR(64) NOT NULL, PRIMARY KEY(user_id, code))" + Database.TABLE_OPTS);
                ready = true;
            } catch (SQLException e) {
                throw new RuntimeException("Could not prepare permissions table", e);
            }
        }
    }

    public Set<Permission> load(String userId) {
        Set<Permission> set = EnumSet.noneOf(Permission.class);
        boolean configured = false;
        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement("SELECT code FROM user_permission WHERE user_id = ?")) {
            ps.setString(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String code = rs.getString(1);
                    if (INIT.equals(code)) {
                        configured = true;
                        continue;
                    }
                    try {
                        set.add(Permission.valueOf(code));
                    } catch (IllegalArgumentException ignored) {
                        // permission no longer exists
                    }
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not load permissions", e);
        }
        return configured ? set : Permission.cashierPreset();
    }

    public void save(String userId, Set<Permission> permissions) {
        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement del = c.prepareStatement("DELETE FROM user_permission WHERE user_id = ?")) {
                    del.setString(1, userId);
                    del.executeUpdate();
                }
                try (PreparedStatement ins = c.prepareStatement(
                        "INSERT INTO user_permission(user_id, code) VALUES(?,?)")) {
                    ins.setString(1, userId);
                    ins.setString(2, INIT);
                    ins.executeUpdate();
                    for (Permission p : permissions) {
                        ins.setString(1, userId);
                        ins.setString(2, p.name());
                        ins.executeUpdate();
                    }
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not save permissions", e);
        }
    }
}