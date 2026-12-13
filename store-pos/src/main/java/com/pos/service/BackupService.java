package com.pos.service;

import com.pos.db.Database;
import com.pos.db.DbConfig;
import com.pos.security.AmcService;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Full MySQL backup and restore written in plain Java (JDBC), so it works on any
 * shop PC even when the "mysqldump" tool is not installed.
 *
 * A backup is a .zip that contains one SQL file (table structure + all rows).
 * The AMC table is never backed up or restored.
 */
public final class BackupService {

    public static final String SQL_ENTRY = "billing_buddy_backup.sql";
    private static final String HEADER = "-- Billing Buddy MySQL backup";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss");
    private static final int MAX_INSERT_BYTES = 512 * 1024;

    private static final Path SETTINGS_FILE = DbConfig.APP_DIR.resolve("backup.properties");

    private BackupService() {
    }

    // =====================================================================
    // SETTINGS
    // =====================================================================

    public record Settings(Path folder, boolean autoDaily, int keep) {
    }

    public static Settings settings() {
        Properties p = new Properties();
        if (Files.exists(SETTINGS_FILE)) {
            try (InputStream in = Files.newInputStream(SETTINGS_FILE)) {
                p.load(in);
            } catch (IOException ignored) {
                // defaults
            }
        }
        Path folder = Path.of(p.getProperty("folder", DbConfig.APP_DIR.resolve("backups").toString()));
        boolean auto = Boolean.parseBoolean(p.getProperty("autoDaily", "true"));
        int keep;
        try {
            keep = Math.max(1, Integer.parseInt(p.getProperty("keep", "30")));
        } catch (NumberFormatException e) {
            keep = 30;
        }
        return new Settings(folder, auto, keep);
    }

    public static void saveSettings(Settings s) throws IOException {
        Files.createDirectories(DbConfig.APP_DIR);
        Properties p = new Properties();
        p.setProperty("folder", s.folder().toString());
        p.setProperty("autoDaily", String.valueOf(s.autoDaily()));
        p.setProperty("keep", String.valueOf(s.keep()));
        try (OutputStream out = Files.newOutputStream(SETTINGS_FILE)) {
            p.store(out, "Billing Buddy - backup settings");
        }
    }

    // =====================================================================
    // BACKUP
    // =====================================================================

    /** Creates a backup in the given folder and returns the file. */
    public static Path backupToFolder(Path folder, String prefix, BiConsumer<String, Integer> progress)
            throws IOException, SQLException {
        Files.createDirectories(folder);
        Path file = folder.resolve(prefix + "_" + LocalDateTime.now().format(STAMP) + ".zip");
        backup(file, progress);
        return file;
    }

    public static void backup(Path zipFile, BiConsumer<String, Integer> progress) throws IOException, SQLException {
        BiConsumer<String, Integer> p = progress == null ? (m, v) -> { } : progress;
        Path tmp = zipFile.resolveSibling(zipFile.getFileName() + ".part");
        try (Connection c = Database.get();
             ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {

            zip.putNextEntry(new ZipEntry(SQL_ENTRY));
            Writer w = new BufferedWriter(new OutputStreamWriter(zip, StandardCharsets.UTF_8));

            List<String> tables = tables(c);
            w.write(HEADER + "\n");
            w.write("-- Created: " + LocalDateTime.now() + "\n");
            w.write("-- Database: " + Database.config().database() + "\n");
            w.write("-- Tables: " + tables.size() + "\n");
            w.write("SET NAMES utf8mb4;\n");
            w.write("SET FOREIGN_KEY_CHECKS=0;\n");

            // Consistent snapshot of all tables while the shop keeps billing.
            boolean snapshot = false;
            try (Statement s = c.createStatement()) {
                s.execute("SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ");
                s.execute("START TRANSACTION WITH CONSISTENT SNAPSHOT");
                snapshot = true;
            } catch (SQLException ignored) {
                // still back up, without snapshot
            }

            int done = 0;
            for (String table : tables) {
                p.accept("Backing up " + table + "...", (int) (done * 100.0 / Math.max(1, tables.size())));
                dumpTable(c, table, w);
                done++;
            }
            w.write("SET FOREIGN_KEY_CHECKS=1;\n");
            w.write("-- END OF BACKUP\n");
            w.flush();
            zip.closeEntry();

            if (snapshot) {
                try (Statement s = c.createStatement()) {
                    s.execute("COMMIT");
                }
            }
        } catch (IOException | SQLException | RuntimeException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }
        Files.move(tmp, zipFile, StandardCopyOption.REPLACE_EXISTING);
        p.accept("Backup completed", 100);
    }

    private static List<String> tables(Connection c) throws SQLException {
        List<String> list = new ArrayList<>();
        try (Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SHOW FULL TABLES WHERE Table_type = 'BASE TABLE'")) {
            while (rs.next()) {
                String t = rs.getString(1);
                if (!t.equalsIgnoreCase(AmcService.tableName())) list.add(t);
            }
        }
        Collections.sort(list);
        return list;
    }

    private static void dumpTable(Connection c, String table, Writer w) throws SQLException, IOException {
        String q = "`" + table.replace("`", "``") + "`";
        w.write("\n-- ----------------------------\n-- Table " + table + "\n-- ----------------------------\n");
        w.write("DROP TABLE IF EXISTS " + q + ";\n");
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SHOW CREATE TABLE " + q)) {
            if (rs.next()) w.write(rs.getString(2) + ";\n");
        }

        try (Statement s = c.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
            s.setFetchSize(500);
            try (ResultSet rs = s.executeQuery("SELECT * FROM " + q)) {
                ResultSetMetaData md = rs.getMetaData();
                int cols = md.getColumnCount();
                StringBuilder cols0 = new StringBuilder();
                for (int i = 1; i <= cols; i++) {
                    if (i > 1) cols0.append(',');
                    cols0.append('`').append(md.getColumnName(i).replace("`", "``")).append('`');
                }
                String prefix = "INSERT INTO " + q + " (" + cols0 + ") VALUES ";
                StringBuilder sb = new StringBuilder();
                while (rs.next()) {
                    StringBuilder row = new StringBuilder("(");
                    for (int i = 1; i <= cols; i++) {
                        if (i > 1) row.append(',');
                        row.append(literal(rs, i, md.getColumnType(i)));
                    }
                    row.append(')');
                    if (sb.length() == 0) {
                        sb.append(prefix).append(row);
                    } else if (sb.length() + row.length() > MAX_INSERT_BYTES) {
                        w.write(sb.append(";\n").toString());
                        sb.setLength(0);
                        sb.append(prefix).append(row);
                    } else {
                        sb.append(',').append(row);
                    }
                }
                if (sb.length() > 0) w.write(sb.append(";\n").toString());
            }
        }
    }

    private static String literal(ResultSet rs, int i, int type) throws SQLException {
        switch (type) {
            case Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY, Types.BLOB -> {
                byte[] b = rs.getBytes(i);
                if (b == null) return "NULL";
                if (b.length == 0) return "''";
                StringBuilder hex = new StringBuilder(b.length * 2 + 3).append("X'");
                for (byte x : b) hex.append(String.format("%02X", x));
                return hex.append('\'').toString();
            }
            case Types.TINYINT, Types.SMALLINT, Types.INTEGER, Types.BIGINT, Types.DECIMAL,
                 Types.NUMERIC, Types.FLOAT, Types.REAL, Types.DOUBLE, Types.BIT, Types.BOOLEAN -> {
                String v = rs.getString(i);
                if (v == null) return "NULL";
                if ("true".equalsIgnoreCase(v)) return "1";
                if ("false".equalsIgnoreCase(v)) return "0";
                return v;
            }
            default -> {
                String v = rs.getString(i);
                return v == null ? "NULL" : quote(v);
            }
        }
    }

    static String quote(String v) {
        StringBuilder sb = new StringBuilder(v.length() + 8).append('\'');
        for (int k = 0; k < v.length(); k++) {
            char ch = v.charAt(k);
            switch (ch) {
                case '\\' -> sb.append("\\\\");
                case '\'' -> sb.append("\\'");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\0' -> sb.append("\\0");
                case '\u001A' -> sb.append("\\Z");
                default -> sb.append(ch);
            }
        }
        return sb.append('\'').toString();
    }

    // =====================================================================
    // RESTORE
    // =====================================================================

    /** Checks that a file is a Billing Buddy backup and returns its header lines. */
    public static List<String> inspect(Path file) throws IOException {
        List<String> head = new ArrayList<>();
        try (BufferedReader r = open(file)) {
            String line;
            while ((line = r.readLine()) != null && head.size() < 5) {
                if (!line.startsWith("--")) break;
                head.add(line.substring(2).trim());
            }
        }
        if (head.isEmpty() || !("-- " + head.get(0)).equals(HEADER)) {
            throw new IOException("This file is not a Billing Buddy backup.");
        }
        return head;
    }

    /**
     * Replaces the current data with the backup. A safety backup of the current data is
     * taken first (returned), so a wrong restore can be undone.
     */
    public static Path restore(Path file, BiConsumer<String, Integer> progress) throws IOException, SQLException {
        BiConsumer<String, Integer> p = progress == null ? (m, v) -> { } : progress;
        inspect(file);
        long total = Math.max(1, uncompressedSize(file));

        p.accept("Saving a safety backup of current data...", 0);
        Path safety = backupToFolder(settings().folder(), "BeforeRestore", null);

        Database.closePool();
        try (Connection c = Database.get(); BufferedReader r = open(file)) {
            try (Statement s = c.createStatement()) {
                s.execute("SET FOREIGN_KEY_CHECKS=0");
                s.execute("SET NAMES utf8mb4");
            }
            StringBuilder stmt = new StringBuilder();
            String line;
            long read = 0;
            int lastPct = -1;
            try (Statement s = c.createStatement()) {
                while ((line = r.readLine()) != null) {
                    read += line.length() + 1;
                    if (stmt.length() == 0 && (line.isBlank() || line.startsWith("--"))) continue;
                    stmt.append(line).append('\n');
                    if (line.endsWith(";")) {
                        String sql = stmt.toString().trim();
                        sql = sql.substring(0, sql.length() - 1);
                        stmt.setLength(0);
                        if (sql.regionMatches(true, 0, "SET FOREIGN_KEY_CHECKS=1", 0, 24)) continue;
                        if (isAmcStatement(sql)) continue;
                        s.execute(sql);
                        int pct = (int) Math.min(99, read * 100 / total);
                        if (pct != lastPct) {
                            lastPct = pct;
                            p.accept("Restoring data...", pct);
                        }
                    }
                }
            } finally {
                try (Statement s = c.createStatement()) {
                    s.execute("SET FOREIGN_KEY_CHECKS=1");
                }
            }
        }
        Database.closePool();
        p.accept("Restore completed", 100);
        return safety;
    }

    private static boolean isAmcStatement(String sql) {
        String t = AmcService.tableName();
        String lower = sql.toLowerCase(Locale.ROOT);
        return lower.startsWith("drop table if exists `" + t + "`")
                || lower.startsWith("create table `" + t + "`")
                || lower.startsWith("insert into `" + t + "`");
    }

    private static BufferedReader open(Path file) throws IOException {
        InputStream in = new BufferedInputStream(Files.newInputStream(file));
        if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            ZipInputStream zin = new ZipInputStream(in);
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.getName().endsWith(".sql")) {
                    return new BufferedReader(new InputStreamReader(zin, StandardCharsets.UTF_8), 1 << 16);
                }
            }
            zin.close();
            throw new IOException("No SQL data found inside the backup zip.");
        }
        return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16);
    }

    private static long uncompressedSize(Path file) {
        try {
            if (!file.toString().toLowerCase(Locale.ROOT).endsWith(".zip")) return Files.size(file);
            try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(file.toFile())) {
                ZipEntry e = z.getEntry(SQL_ENTRY);
                return e == null || e.getSize() <= 0 ? Files.size(file) * 8 : e.getSize();
            }
        } catch (IOException e) {
            return 1;
        }
    }

    // =====================================================================
    // AUTOMATIC DAILY BACKUP
    // =====================================================================

    /** Takes one automatic backup per day (if enabled) and keeps only the newest N. Never throws. */
    public static Path autoBackupIfDue() {
        Settings s = settings();
        if (!s.autoDaily()) return null;
        try {
            Files.createDirectories(s.folder());
            String today = "AutoBackup_" + LocalDate.now();
            try (Stream<Path> files = Files.list(s.folder())) {
                if (files.anyMatch(f -> f.getFileName().toString().startsWith(today))) return null;
            }
            Path made = backupToFolder(s.folder(), "AutoBackup", null);
            prune(s.folder(), "AutoBackup_", s.keep());
            return made;
        } catch (Exception e) {
            System.err.println("Automatic backup failed: " + e.getMessage());
            return null;
        }
    }

    private static void prune(Path folder, String prefix, int keep) throws IOException {
        List<Path> list;
        try (Stream<Path> files = Files.list(folder)) {
            list = files.filter(f -> f.getFileName().toString().startsWith(prefix)
                            && f.getFileName().toString().endsWith(".zip"))
                    .sorted(Comparator.comparing((Path f) -> f.getFileName().toString()).reversed())
                    .toList();
        }
        for (int i = keep; i < list.size(); i++) Files.deleteIfExists(list.get(i));
    }

    /** Backups in a folder, newest first. */
    public static List<Path> list(Path folder) {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))
                    .sorted(Comparator.comparing((Path f) -> {
                        try {
                            return Files.getLastModifiedTime(f).toMillis();
                        } catch (IOException e) {
                            return 0L;
                        }
                    }).reversed())
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }
}
