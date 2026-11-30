# SmartPOS – Desktop POS starter

## Stack
- Java 17+
- Maven
- Java Swing + FlatLaf
- SQLite database stored at `~/.storepos/pos.db`

## Run
```bash
mvn clean compile exec:java
```

## First login
- Username: `admin`
- Password: `Admin@123`

Change the starter password before production use. User passwords are stored as salted PBKDF2 hashes, not plain text.

## Current modules
- Login and in-memory user session
- Admin/Cashier roles
- Admin user management: create users, edit full name/role, activate/deactivate, reset password
- Product master
- Supplier master (create supplier records)
- Purchase orders with draft creation and partial/full Goods Receipt Notes (GRN)
- GRN captures supplier invoice number/date, received quantities, receiver and notes
- Partial receipts are supported; stock increases only by actual received quantities
- GRN history and received-item details; stock movements reference the GRN
- Sales billing with hold/resume

## User management rules
- Only an authenticated ADMIN can open User Management.
- Usernames are unique (case-insensitive).
- Passwords must contain at least 8 characters.
- The currently logged-in admin cannot deactivate their own account.
- The application prevents demoting/deactivating the last active administrator.

## Purchase receiving workflow
- A purchase order can be `DRAFT`, `PARTIALLY_RECEIVED`, or `RECEIVED`.
- Create a GRN when goods physically arrive and enter the quantity received for each PO line.
- A GRN is a stock receipt document; supplier payable/accounting posting is a separate purchase-invoice step and is not implemented yet.
- The database startup migration adds `received_qty` to existing `purchase_order_item` tables and creates GRN tables without deleting existing records.

## Database
The current project continues to use SQLite to preserve the existing local database and working billing features. Do not switch the connection to MySQL until a separate migration step is planned and tested.

## Inventory Masters (new)
Admin users can open **Inventory Masters** from the dashboard to maintain Item Group, Brand, Section, Rack and Tax masters. Records can be added and deactivated (not hard-deleted). The SQLite schema creates `item_group`, `brand`, `section`, `rack` and `tax_master` tables automatically. Product-to-master linking is the next implementation step.


## UI Foundation Update

- Added a shared SmartPOS UI theme (`com.pos.ui.UITheme`).
- Applied consistent FlatLaf defaults for typography, tables, tabs, fields and controls.
- Refreshed Inventory Masters layout and action styling without changing DAO/database behavior.
- Other screens will be migrated incrementally to the shared design system.
