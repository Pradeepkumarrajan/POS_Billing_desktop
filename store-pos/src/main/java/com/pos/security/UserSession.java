package com.pos.security;

/** Current authenticated desktop user. */
public final class UserSession {
    private static UserSession current;
    private final String userId;
    private final String username;
    private final String fullName;
    private final String role;

    public UserSession(String userId, String username, String fullName, String role) {
        this.userId = userId;
        this.username = username;
        this.fullName = fullName;
        this.role = role;
    }
    public static void start(UserSession session) { current = session; }
    public static UserSession current() { return current; }
    public static void end() { current = null; }
    public String userId() { return userId; }
    public String username() { return username; }
    public String fullName() { return fullName; }
    public String role() { return role; }
    public boolean isAdmin() { return "ADMIN".equals(role); }
}
