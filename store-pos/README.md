# Prixo Billing (Prixo Billing) - MySQL edition

Java Swing desktop POS. All data is stored in **MySQL** (SQLite is no longer used).

## Requirements
- Java 17+ and Maven (to build)
- MySQL 8.x (or 5.7+/MariaDB 10.5+) running on this PC or on another PC in the shop

## Run
```bash
mvn clean package
java -jar target/store-pos-0.2.0.jar
# or during development:
mvn clean compile exec:java
```

## First start
1. The app tries to connect to MySQL (`localhost:3306`, user `root`, database `billing_buddy`).
2. If it cannot connect, the **MySQL Database Connection** screen opens. Enter host, port,
   database name, user and password, press *Test Connection*, then *Save & Connect*.
3. The database and all tables are created automatically.
4. Settings are saved in `~/.storepos/db.properties` (Windows: `C:\Users\<you>\.storepos\db.properties`).
   They can also be passed as `-Dpos.db.host=... -Dpos.db.port=... -Dpos.db.database=... -Dpos.db.user=... -Dpos.db.password=...`.

Recommended: create a dedicated MySQL user instead of `root`:
```sql
CREATE USER 'billing'@'%' IDENTIFIED BY 'StrongPassword';
GRANT ALL PRIVILEGES ON billing_buddy.* TO 'billing'@'%';
```
For several billing counters, install MySQL on one PC and point every counter to that PC's IP.

## First login
- Username `admin` / Password `Admin@123` (change it in User Management).

## Backup & Restore (admin only)
Dashboard -> SETTINGS -> **Backup & Restore**
- **Backup Now** - saves a `.zip` in the backup folder.
- **Backup to Pen Drive / Other...** - choose any location.
- **Restore Selected / Restore from File** - replaces current data (you must type RESTORE;
  a safety backup of the current data is taken first).
- **Automatic daily backup** when the app starts (keeps the last N, default 30).
- Backups are written in plain Java, so `mysqldump` is *not* required.
- The AMC table is never part of a backup, so restoring an old backup cannot change the AMC date.

## AMC (Annual Maintenance Contract) lock - developer only
- On the **login screen**: click **AMC (service access)** or press **Ctrl+Shift+A**.
- Enter the **developer password**, then set the AMC end date.
- Default developer password: `Pradeep@AMC#2026`  -> **change it** (button *Change developer password*).
- Shop admins / users cannot open or change the AMC date; they do not have the developer password.
- Login shows "AMC valid till ...", warns 30 days before the end, and **blocks sign-in after the end date**.
- The AMC record is signed. If someone edits it directly in MySQL, login is blocked until you reset it.
  Copies are also kept in `~/.storepos/amc.lic` and the Java user preferences, and restored if one is deleted.
- Date is read from the MySQL server; moving the PC clock backwards is detected.
- Before shipping to a customer: change `SECRET` and the built-in default password hash in
  `com.pos.security.AmcService` (`java -cp target/store-pos-0.2.0.jar com.pos.security.AmcTool "NewPassword"`).

## Notes for developers
- `com.pos.db.Database` holds the schema and a small connection pool.
- Money / quantity columns are kept as `VARCHAR` text exactly like before (BigDecimal-safe); timestamps are `BIGINT` milliseconds.
- Line items keep their order through a `seq AUTO_INCREMENT` column (replaces SQLite `rowid`).
- The old SQLite file (`~/.storepos/pos.db`) is not migrated automatically.
