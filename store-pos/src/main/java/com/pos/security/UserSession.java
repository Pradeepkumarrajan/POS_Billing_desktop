package com.pos.security;

import com.pos.dao.PermissionDao;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Current authenticated desktop user. */
public final class UserSession {
    private static UserSession current;
    private final String userId;
    private final String username;
    private final String fullName;
    private final String role;
    private final Set<Permission> permissions;

    public UserSession(String userId, String username, String fullName, String role) {
        this.userId = userId;
        this.username = username;
        this.fullName = fullName;
        this.role = role;
        this.permissions = loadPermissions(userId, role);
    }

    private static Set<Permission> loadPermissions(String userId, String role) {
        if ("ADMIN".equals(role)) return EnumSet.allOf(Permission.class);
        try {
            return new PermissionDao().load(userId);
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            return Permission.cashierPreset();
        }
    }

    public static void start(UserSession session) { current = session; }
    public static UserSession current() { return current; }
    public static void end() { current = null; }
    public String userId() { return userId; }
    public String username() { return username; }
    public String fullName() { return fullName; }
    public String role() { return role; }
    public boolean isAdmin() { return "ADMIN".equals(role); }

    /** Admins can do everything; other users only what the admin ticked for them. */
    public boolean can(Permission p) { return isAdmin() || permissions.contains(p); }

    public Set<Permission> permissions() { return Collections.unmodifiableSet(permissions); }
}