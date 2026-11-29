# ATM Banking Simulator (JavaFX, Threads, JDBC)

COMP228 Java Programming, Section 005, Week 11 Lab 10. Tolga Unal.

Desktop ATM for the fictional **Campus Bank**. A user logs in with a sample account number and PIN,
sees the balance, deposits, withdraws and reviews the transaction history. JavaFX is the user
interface, every database operation runs on a background thread, and MySQL is accessed with JDBC.

> Educational simulation only. All accounts, names and PINs are fictional. The program does not
> connect to any real bank, payment network or card.

## Features

- **Login** with account number and 4-digit PIN. Both fields are checked first; a wrong PIN or an
  unknown account gives the same message, and the stored PIN (a salted PBKDF2 hash) is never shown.
- **Dashboard** with the customer name, the masked account number (`****0001`), the balance and a
  clock that keeps ticking while the database works.
- **Deposit and Withdraw.** The amount must be positive, with at most two decimals, up to $10,000.00.
  A withdrawal larger than the balance is rejected. The status bar shows *Processing*,
  *Successful* or *Failed*.
- **Refresh Balance**, **Transaction History** (TableView, newest first: ID, date/time, type,
  amount, balance after) and **Logout**.
- **Concurrency Test** window: two worker threads withdraw from the same account at the same
  moment and ask for more than the balance together. Only the valid withdrawal succeeds.

## Software versions

| Software | Version |
|---|---|
| Java (compiler compliance) | Java SE 25 (also compiled with JDK 27 using `--release 25`) |
| JavaFX SDK | 25.0.5 |
| MySQL Connector/J | 26.10.0 |
| MySQL Community Server | 26.10.0 (MySQL 8 or newer works) |
| IDE | Eclipse IDE with e(fx)clipse, regular Java project (no Maven) |

## Setup

1. **Database.** Open `database/campus_atm_db.sql` in MySQL Workbench and run it (or
   `mysql -u root -p < database/campus_atm_db.sql`). It creates `campus_atm_db`, the `accounts`
   and `transactions` tables and three fictional accounts. Running it again resets the sample data.
2. **Database settings.** Copy `db.properties.example` to `db.properties` in the project folder and
   enter your MySQL user and password. `db.properties` is ignored by git.
   `demo.delay.ms=1000` adds one second to every database operation so the *Processing* state and
   the row lock are easy to see in class; use `0` for normal speed.
3. **Eclipse.** File > Import > General > Existing Projects into Workspace, select this folder.
4. **Libraries** (configured manually, as in class). Project > Properties > Java Build Path >
   Libraries:
   - *Modulepath:* the JavaFX SDK `lib/*.jar` files (`javafx-sdk-25.0.5/lib`).
   - *Classpath:* `mysql-connector-j-26.10.0.jar`.

   The `.classpath` file already points to these JARs on the development computer; if your
   folders are different, remove the entries and add the JARs again from your own folders.
5. **Run** `ca.campusbank.atm.MainApp` (Run As > Java Application).

## Sample accounts (fictional test data)

| Account number | PIN | Customer | Starting balance |
|---|---|---|---|
| 20260001 | 1234 | Jordan Lee | $500.00 |
| 20260002 | 4321 | Sam Taylor | $250.00 |
| 20260003 | 2468 | Riley Chen | $100.00 (use it for the concurrency test) |

Each account starts with one opening DEPOSIT row in its history.

## Project structure

```
Wk11Lab10_ATM_TolgaUnal005/
├── database/campus_atm_db.sql        tables, constraints, sample accounts
├── db.properties.example             copy to db.properties (local password, not in git)
├── docs/                             explanation (threads and data integrity), screenshots
└── src/
    ├── module-info.java
    └── ca/campusbank/atm/
        ├── MainApp.java              starts JavaFX, switches between login and dashboard
        ├── atm.css                   styles
        ├── controller/               JavaFX screens and their event handlers
        │   ├── LoginController.java
        │   ├── DashboardController.java
        │   ├── ConcurrencyTestController.java
        │   ├── Background.java       worker thread pool for JavaFX Tasks
        │   └── Money.java            $ formatting
        ├── service/                  ATM rules, no JavaFX code
        │   ├── AtmService.java       login, balance, deposit, withdraw, history, validation
        │   ├── PinHasher.java        salted PBKDF2 PIN hashes
        │   └── AtmException.java     errors with user-friendly messages
        ├── dao/                      JDBC only
        │   ├── DatabaseConnection.java
        │   ├── AccountDao.java
        │   └── TransactionDao.java
        └── model/                    Account, BankTransaction, TransactionType
```

Database access is kept out of the JavaFX event handlers: a handler only validates the input and
starts a `Task`; the `Task` calls `AtmService`, which uses the DAO classes.

## How the main requirements are met

| Requirement | Where |
|---|---|
| Database work off the JavaFX Application Thread | every operation is a `javafx.concurrent.Task` run by `Background` (daemon threads `atm-worker-N`) |
| Progress and disabled buttons | `setBusy(...)` in `LoginController` and `DashboardController` |
| Safe UI updates | only in `setOnSucceeded` / `setOnFailed`, which JavaFX runs on the Application Thread |
| PreparedStatement and try-with-resources | all SQL in `AccountDao` and `TransactionDao`; connections in `AtmService` |
| BigDecimal for money | `Account`, `BankTransaction`, `AtmService.parseAmount` |
| One unit of work | `AtmService.process`: auto-commit off, `SELECT ... FOR UPDATE`, check, `UPDATE`, `INSERT`, commit, rollback on any error |
| Overdraft prevention under concurrency | the row lock; plus `CHECK (balance >= 0)` in the table as a safety net |

A longer explanation is in `docs/ATM_Threads_and_Data_Integrity.docx`.

## Testing checklist

The service layer was tested automatically against a local test copy of the database; the screens
were checked with the same data.

| Test | Action | Expected | Result |
|---|---|---|---|
| Valid login | 20260001 / 1234 | Dashboard for Jordan Lee | Pass |
| Invalid login | 20260001 / 9999 | "The account number or PIN is incorrect."; no account details | Pass |
| Empty fields | Login with empty fields | "Enter both your account number and your PIN." | Pass |
| Deposit | 50.00 | Balance +50.00, history row added | Pass ($500.00 to $550.00) |
| Withdrawal | 20.00 | Balance -20.00, history row added | Pass ($550.00 to $530.00) |
| Insufficient funds | 9999.99 | Rejected, balance unchanged | Pass |
| Invalid amount | 0, -5, abc, 12.345, 1e3, 10000.01 | Validation error, no database change | Pass |
| Database unavailable | Stop MySQL, then log in or refresh | Friendly message, window keeps responding | Pass |
| Concurrent withdrawals | Riley Chen $100.00, A $60.00 + B $60.00 | One succeeds, one is rejected, final $40.00 | Pass |
| Refresh history | After a transaction | New row appears first | Pass |

Concurrency test output (in-app window, account 20260003, `demo.delay.ms=1000`, run on 2026-11-28):

```
Starting balance $100.00. Requested A $60.00 + B $60.00 = $120.00 (more than the balance)
Both worker threads are waiting at the gate. Opening the gate now.
Worker B (atm-worker-2) withdraw $60.00: SUCCESS, balance after: $40.00 [1.03 s]
Worker A (atm-worker-1) withdraw $60.00: REJECTED, Insufficient funds. Your balance is $40.00,
  so $60.00 cannot be withdrawn. [2.04 s]
Final balance $40.00 = starting $100.00 - successful withdrawals $60.00.
Result: correct. The balance never went below zero.
```

Worker A took about twice as long because it waited for Worker B's row lock, then read the new
balance ($40.00) instead of the old one. Which worker gets the lock first changes from run to run;
the result is always one success, one rejection and a final balance of $40.00.

## Screenshots

In `docs/screenshots/`:

| File | Shows |
|---|---|
| `01_login.png` | Login screen with account 20260001 and the masked PIN |
| `02_dashboard.png` | Dashboard of Jordan Lee, balance $500.00 |
| `03_deposit.png` | Deposit of $50.00, new balance $550.00 |
| `04_withdrawal.png` | Withdrawal of $20.00, new balance $530.00 |
| `05_transaction_history.png` | Transaction history, newest first (3 rows) |
| `06_concurrency_start_balance.png` | Riley Chen before the test, balance $100.00 |
| `07_concurrency_test.png` | Concurrency test: one withdrawal succeeds, one is rejected, final balance $40.00 |
