package com.pos.security;

import com.pos.db.Database;
import com.pos.db.DbConfig;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.prefs.Preferences;

/**
 * AMC (Annual Maintenance Contract) lock.
 *
 * - Only the developer (service provider) can set the AMC end date, using the
 *   developer password. Shop admins / users cannot change it from the app.
 * - The AMC record is signed (HMAC-SHA256). If anyone edits it directly in MySQL,
 *   the signature breaks and login is blocked until the developer resets it.
 * - Three signed copies are kept: MySQL table app_amc, ~/.storepos/amc.lic and the
 *   Java user preferences store. Deleting one copy restores it from the others.
 * - Time is taken from the MySQL server, and moving the clock backwards is detected.
 * - The app_amc table is never included in backups, so restoring an old backup
 *   cannot bring back an old AMC date.
 */
public final class AmcService {

    // ---------------------------------------------------------------------
    // DEVELOPER SETTINGS  (change SECRET before you ship to customers)
    // ---------------------------------------------------------------------

    /** Secret used to sign the AMC record. Change it to your own long random text. */
    private static final String SECRET = "BillingBuddy::AMC::7c1f9a4e-2b6d-4f0a-9e85-31d6a0c4b2f7::Pradeep";

    /** Default developer password = "Pradeep@AMC#2026" (only the hash is stored here). */
    private static final String DEFAULT_DEV_SALT = "5f6GYIoIw/n3b6k0jyXBbw==";
    private static final String DEFAULT_DEV_HASH = "G92fZk7/V3RrAeUbQP+IVT2SyCXZFDu4pakA3FI4bJg=";

    /** Show a reminder this many days before the AMC ends. */
    public static final int WARN_DAYS = 30;

    /** How far back the clock may move (multi-counter clock differences) before we block. */
    private static final long CLOCK_TOLERANCE_MS = 2L * 24 * 60 * 60 * 1000;

    /** Contact text shown when the AMC has expired. */
    public static final String CONTACT = "Please contact your software service provider to renew the AMC.";

    public static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private static final Path FILE = DbConfig.APP_DIR.resolve("amc.lic");
    private static final String PREF_NODE = "com/pos/billingbuddy/amc";
    private static final String TABLE = "app_amc";

    private AmcService() {
    }

    // ---------------------------------------------------------------------
    // STATUS
    // ---------------------------------------------------------------------

    public enum State { ACTIVE, EXPIRING_SOON, EXPIRED, NOT_ACTIVATED, TAMPERED, CLOCK_TAMPERED }

    public record Status(State state, LocalDate endDate, long daysLeft, String message) {
        public boolean loginAllowed() {
            return state == State.ACTIVE || state == State.EXPIRING_SOON;
        }

        public String endText() {
            return endDate == null ? "-" : endDate.format(DISPLAY);
        }
    }

    /** The signed record. */
    private record Amc(LocalDate end, String devSalt, String devHash, long lastSeen, long version, String note) {
        String payload() {
            return "v1|" + (end == null ? "" : end.toString()) + "|" + devSalt + "|" + devHash + "|"
                    + lastSeen + "|" + version + "|" + b64(note == null ? "" : note);
        }

        static Amc parse(String payload) {
            String[] p = payload.split("\\|", -1);
            if (p.length != 7 || !"v1".equals(p[0])) throw new IllegalArgumentException("bad AMC payload");
            LocalDate end = p[1].isBlank() ? null : LocalDate.parse(p[1]);
            return new Amc(end, p[2], p[3], Long.parseLong(p[4]), Long.parseLong(p[5]), unb64(p[6]));
        }
    }

    private record Copy(String payload, String sig) {
    }

    /** Current AMC status. Also records "last seen" time to detect a clock moved backwards. */
    public static synchronized Status status() {
        Load l = load();
        if (l.tampered) {
            return new Status(State.TAMPERED, null, 0,
                    "AMC licence data has been modified or is damaged. " + CONTACT);
        }
        Amc a = l.amc;
        if (a == null || a.end() == null) {
            return new Status(State.NOT_ACTIVATED, null, 0,
                    "AMC is not activated on this installation. " + CONTACT);
        }
        long now = Database.serverTimeMillis();
        if (now + CLOCK_TOLERANCE_MS < a.lastSeen()) {
            return new Status(State.CLOCK_TAMPERED, a.end(), 0,
                    "The system date looks incorrect (moved backwards). Correct the date/time or " + CONTACT);
        }
        if (now > a.lastSeen()) {
            // remember the newest time we have seen
            write(new Amc(a.end(), a.devSalt(), a.devHash(), now, a.version(), a.note()), false);
        }
        LocalDate today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate();
        long days = ChronoUnit.DAYS.between(today, a.end());
        if (days < 0) {
            return new Status(State.EXPIRED, a.end(), days,
                    "AMC expired on " + a.end().format(DISPLAY) + ". " + CONTACT);
        }
        if (days <= WARN_DAYS) {
            return new Status(State.EXPIRING_SOON, a.end(), days,
                    days == 0 ? "AMC ends TODAY (" + a.end().format(DISPLAY) + "). Please renew."
                            : "AMC ends in " + days + " day(s) on " + a.end().format(DISPLAY) + ". Please renew.");
        }
        return new Status(State.ACTIVE, a.end(), days, "AMC valid till " + a.end().format(DISPLAY));
    }

    // ---------------------------------------------------------------------
    // DEVELOPER ACTIONS (all need the developer password)
    // ---------------------------------------------------------------------

    public static synchronized boolean verifyDeveloper(char[] password) {
        Load l = load();
        // If the data was tampered with, only the built-in default developer password can recover it.
        if (l.amc == null || l.tampered) {
            return PasswordUtil.verify(password, DEFAULT_DEV_SALT, DEFAULT_DEV_HASH);
        }
        return PasswordUtil.verify(password, l.amc.devSalt(), l.amc.devHash());
    }

    /** Sets (or renews) the AMC end date. Also clears a tamper / clock lock. */
    public static synchronized void setAmcDate(char[] devPassword, LocalDate end, String note) {
        if (!verifyDeveloper(devPassword)) throw new SecurityException("Wrong developer password.");
        if (end == null) throw new IllegalArgumentException("Choose an AMC end date.");
        Load l = load();
        String salt = (l.amc == null || l.tampered) ? DEFAULT_DEV_SALT : l.amc.devSalt();
        String hash = (l.amc == null || l.tampered) ? DEFAULT_DEV_HASH : l.amc.devHash();
        long version = (l.amc == null ? 0 : l.amc.version()) + 1;
        long now = Database.serverTimeMillis();
        write(new Amc(end, salt, hash, now, version, note), true);
    }

    public static synchronized void changeDeveloperPassword(char[] current, char[] newPassword) {
        if (!verifyDeveloper(current)) throw new SecurityException("Wrong developer password.");
        if (newPassword == null || newPassword.length < 8) {
            throw new IllegalArgumentException("New developer password must have at least 8 characters.");
        }
        Load l = load();
        PasswordUtil.PasswordHash h = PasswordUtil.hash(newPassword);
        Amc base = (l.amc == null || l.tampered) ? null : l.amc;
        long version = (l.amc == null ? 0 : l.amc.version()) + 1;
        write(new Amc(base == null ? null : base.end(), h.salt(), h.hash(),
                Database.serverTimeMillis(), version, base == null ? "" : base.note()), true);
    }

    public static synchronized String note() {
        Load l = load();
        return l.amc == null || l.tampered || l.amc.note() == null ? "" : l.amc.note();
    }

    // ---------------------------------------------------------------------
    // STORAGE (3 signed copies)
    // ---------------------------------------------------------------------

    private static final class Load {
        Amc amc;
        boolean tampered;
    }

    private static Load load() {
        Load out = new Load();
        List<Copy> copies = new ArrayList<>();
        Copy db = readDb();
        Copy file = readFile();
        Copy pref = readPrefs();
        if (db != null) copies.add(db);
        if (file != null) copies.add(file);
        if (pref != null) copies.add(pref);

        Amc best = null;
        for (Copy c : copies) {
            if (!verifySig(c)) {
                out.tampered = true;
                continue;
            }
            try {
                Amc a = Amc.parse(c.payload());
                if (best == null || a.version() > best.version()
                        || (a.version() == best.version() && a.lastSeen() > best.lastSeen())) {
                    best = a;
                }
            } catch (RuntimeException e) {
                out.tampered = true;
            }
        }
        out.amc = best;
        // Self-heal: if a copy is missing or older, write the newest one everywhere.
        if (best != null && !out.tampered) {
            String p = best.payload();
            boolean stale = db == null || file == null || pref == null
                    || !p.equals(db.payload()) || !p.equals(file.payload()) || !p.equals(pref.payload());
            if (stale) write(best, false);
        }
        return out;
    }

    private static void write(Amc a, boolean strict) {
        Copy c = new Copy(a.payload(), sign(a.payload()));
        boolean anyOk = false;
        try {
            writeDb(c);
            anyOk = true;
        } catch (SQLException e) {
            if (strict) throw new RuntimeException("Could not save AMC to the database: " + e.getMessage(), e);
        }
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, c.payload() + "\n" + c.sig() + "\n", StandardCharsets.UTF_8);
            anyOk = true;
        } catch (IOException ignored) {
            // other copies still exist
        }
        try {
            Preferences node = Preferences.userRoot().node(PREF_NODE);
            node.put("payload", c.payload());
            node.put("sig", c.sig());
            node.flush();
            anyOk = true;
        } catch (Exception ignored) {
            // other copies still exist
        }
        if (strict && !anyOk) throw new RuntimeException("Could not save the AMC details.");
    }

    private static void ensureTable(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS " + TABLE + " ("
                    + "id INT NOT NULL PRIMARY KEY, payload TEXT NOT NULL, "
                    + "signature VARCHAR(128) NOT NULL, updated_at BIGINT NOT NULL)" + Database.TABLE_OPTS);
        }
    }

    private static Copy readDb() {
        try (Connection c = Database.get()) {
            ensureTable(c);
            try (PreparedStatement ps = c.prepareStatement("SELECT payload, signature FROM " + TABLE + " WHERE id = 1");
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Copy(rs.getString(1), rs.getString(2)) : null;
            }
        } catch (SQLException e) {
            return null;
        }
    }

    private static void writeDb(Copy copy) throws SQLException {
        try (Connection c = Database.get()) {
            ensureTable(c);
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO " + TABLE + "(id, payload, signature, updated_at) VALUES (1, ?, ?, ?) "
                    + "ON DUPLICATE KEY UPDATE payload = VALUES(payload), signature = VALUES(signature), "
                    + "updated_at = VALUES(updated_at)")) {
                ps.setString(1, copy.payload());
                ps.setString(2, copy.sig());
                ps.setLong(3, System.currentTimeMillis());
                ps.executeUpdate();
            }
        }
    }

    private static Copy readFile() {
        try {
            if (!Files.exists(FILE)) return null;
            List<String> lines = Files.readAllLines(FILE, StandardCharsets.UTF_8);
            if (lines.size() < 2) return new Copy("", "");
            return new Copy(lines.get(0).trim(), lines.get(1).trim());
        } catch (IOException e) {
            return null;
        }
    }

    private static Copy readPrefs() {
        try {
            Preferences node = Preferences.userRoot().node(PREF_NODE);
            String p = node.get("payload", null);
            String s = node.get("sig", null);
            return p == null ? null : new Copy(p, s == null ? "" : s);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------------------------------------------------------------
    // SIGNING
    // ---------------------------------------------------------------------

    private static String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Signing unavailable", e);
        }
    }

    private static boolean verifySig(Copy c) {
        if (c.payload() == null || c.sig() == null || c.payload().isEmpty()) return false;
        return MessageDigest.isEqual(sign(c.payload()).getBytes(StandardCharsets.UTF_8),
                c.sig().getBytes(StandardCharsets.UTF_8));
    }

    private static String b64(String s) {
        return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String unb64(String s) {
        return s.isEmpty() ? "" : new String(Base64.getDecoder().decode(s), StandardCharsets.UTF_8);
    }

    /** Table name, so backups can skip it. */
    public static String tableName() {
        return TABLE;
    }
}
