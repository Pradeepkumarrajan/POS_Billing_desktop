package com.pos.db;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Properties;

/**
 * MySQL connection settings.
 * Saved in  ~/.storepos/db.properties  (Windows: C:\Users\<you>\.storepos\db.properties).
 *
 * Every value can also be given on the command line, e.g.
 *   java -Dpos.db.host=192.168.1.10 -Dpos.db.password=secret -jar store-pos.jar
 */
public record DbConfig(String host, int port, String database, String user, String password, String extraUrl) {

    public static final Path APP_DIR = Path.of(System.getProperty("user.home"), ".storepos");
    public static final Path FILE = APP_DIR.resolve("db.properties");

    public static DbConfig defaults() {
        return new DbConfig("localhost", 3306, "billing_buddy", "root", "", "");
    }

    /** JDBC URL for the database itself (it is created on first run if missing). */
    public String jdbcUrl() {
        String override = System.getProperty("pos.db.url");
        if (override != null && !override.isBlank()) return override;
        return "jdbc:mysql://" + host + ":" + port + "/" + database
                + "?createDatabaseIfNotExist=true"
                + "&useUnicode=true&characterEncoding=UTF-8"
                + "&useSSL=false&allowPublicKeyRetrieval=true"
                + "&rewriteBatchedStatements=true"
                + "&connectTimeout=8000"
                + (extraUrl == null || extraUrl.isBlank() ? "" : "&" + extraUrl.trim());
    }

    public static DbConfig load() {
        DbConfig d = defaults();
        Properties p = new Properties();
        if (Files.exists(FILE)) {
            try (InputStream in = Files.newInputStream(FILE)) {
                p.load(in);
            } catch (IOException ignored) {
                // fall back to defaults
            }
        }
        String host = pick(p, "host", d.host());
        int port;
        try {
            port = Integer.parseInt(pick(p, "port", String.valueOf(d.port())).trim());
        } catch (NumberFormatException e) {
            port = 3306;
        }
        String db = pick(p, "database", d.database());
        String user = pick(p, "user", d.user());
        String pass = decode(pick(p, "password", ""));
        String extra = pick(p, "extraUrl", "");
        return new DbConfig(host, port, db, user, pass, extra);
    }

    public void save() throws IOException {
        Files.createDirectories(APP_DIR);
        Properties p = new Properties();
        p.setProperty("host", host);
        p.setProperty("port", String.valueOf(port));
        p.setProperty("database", database);
        p.setProperty("user", user);
        p.setProperty("password", encode(password));
        p.setProperty("extraUrl", extraUrl == null ? "" : extraUrl);
        try (OutputStream out = Files.newOutputStream(FILE)) {
            p.store(out, "Billing Buddy - MySQL connection settings");
        }
    }

    public static boolean exists() {
        return Files.exists(FILE);
    }

    private static String pick(Properties p, String key, String def) {
        String sys = System.getProperty("pos.db." + key);
        if (sys != null) return sys;
        return p.getProperty(key, def);
    }

    // Light obfuscation so the password is not stored as plain readable text.
    private static String encode(String s) {
        if (s == null || s.isEmpty()) return "";
        return "b64:" + Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String decode(String s) {
        if (s == null) return "";
        if (s.startsWith("b64:")) {
            try {
                return new String(Base64.getDecoder().decode(s.substring(4)), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                return "";
            }
        }
        return s;
    }

    /** Database names are used inside SQL, so only allow safe characters. */
    public static boolean validDatabaseName(String name) {
        return name != null && name.matches("[A-Za-z0-9_]{1,64}");
    }
}
