package ca.campusbank.atm.service;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import ca.campusbank.atm.dao.AccountDao;
import ca.campusbank.atm.dao.DatabaseConnection;
import ca.campusbank.atm.dao.TransactionDao;
import ca.campusbank.atm.model.Account;
import ca.campusbank.atm.model.BankTransaction;
import ca.campusbank.atm.model.TransactionType;

/**
 * ATM operations: login, balance, deposit, withdrawal and history.
 *
 * This class has no JavaFX code. Every method talks to MySQL and can take time, so the
 * controllers always call it from a background JavaFX Task, never from an event handler directly.
 */
public class AtmService {

    /** Highest amount for one deposit or withdrawal. */
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("10000.00");
    private static final int HISTORY_LIMIT = 100;
    private static final Pattern ACCOUNT_NUMBER = Pattern.compile("\\d{4,20}");
    private static final Pattern PIN = Pattern.compile("\\d{4}");
    private static final Pattern AMOUNT = Pattern.compile("\\d{1,10}(\\.\\d{1,2})?");
    private static final Pattern TOO_PRECISE = Pattern.compile("\\d+\\.\\d{3,}");

    private final AccountDao accountDao = new AccountDao();
    private final TransactionDao transactionDao = new TransactionDao();

    // ------------------------------------------------------------------ input validation (no database)

    /** Checks the login fields before any database work. */
    public static void validateLoginInput(String accountNumber, String pin) throws AtmException {
        if (accountNumber == null || accountNumber.isBlank() || pin == null || pin.isBlank()) {
            throw new AtmException("Enter both your account number and your PIN.");
        }
        if (!ACCOUNT_NUMBER.matcher(accountNumber).matches()) {
            throw new AtmException("The account number contains digits only.");
        }
        if (!PIN.matcher(pin).matches()) {
            throw new AtmException("The PIN has exactly 4 digits.");
        }
    }

    /**
     * Turns the text of the amount field into a BigDecimal with two decimals.
     * Rejects empty, zero, negative, malformed and too precise amounts.
     */
    public static BigDecimal parseAmount(String text) throws AtmException {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            throw new AtmException("Enter an amount, for example 50.00.");
        }
        if (value.startsWith("-")) {
            throw new AtmException("The amount must be greater than zero.");
        }
        if (TOO_PRECISE.matcher(value).matches()) {
            throw new AtmException("Use at most two decimal places (cents).");
        }
        if (!AMOUNT.matcher(value).matches()) {
            throw new AtmException("\"" + value + "\" is not a valid amount. Use digits, for example 50.00.");
        }
        BigDecimal amount = new BigDecimal(value).setScale(2);
        validateAmount(amount);
        return amount;
    }

    private static void validateAmount(BigDecimal amount) throws AtmException {
        if (amount == null || amount.signum() <= 0) {
            throw new AtmException("The amount must be greater than zero.");
        }
        if (amount.scale() > 2) {
            throw new AtmException("Use at most two decimal places (cents).");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new AtmException("The maximum for one transaction is $10,000.00.");
        }
    }

    // ------------------------------------------------------------------ database operations

    /** Returns the account if the account number and PIN are correct. */
    public Account login(String accountNumber, String pin) throws AtmException {
        validateLoginInput(accountNumber, pin);
        try (Connection connection = DatabaseConnection.getConnection()) {
            demoPause();
            Optional<String> storedHash = accountDao.findPinHash(connection, accountNumber);
            // Same message for "no such account" and "wrong PIN", so the screen gives no hint.
            if (storedHash.isEmpty() || !PinHasher.matches(pin, storedHash.get())) {
                throw new AtmException("The account number or PIN is incorrect.");
            }
            return accountDao.findByNumber(connection, accountNumber)
                    .orElseThrow(() -> new AtmException("The account number or PIN is incorrect."));
        } catch (SQLException exception) {
            throw AtmException.database(exception);
        }
    }

    /** Reads the current balance again (Refresh Balance). */
    public Account refresh(int accountId) throws AtmException {
        try (Connection connection = DatabaseConnection.getConnection()) {
            demoPause();
            return accountDao.findById(connection, accountId)
                    .orElseThrow(() -> new AtmException("The account no longer exists."));
        } catch (SQLException exception) {
            throw AtmException.database(exception);
        }
    }

    public List<BankTransaction> history(int accountId) throws AtmException {
        try (Connection connection = DatabaseConnection.getConnection()) {
            demoPause();
            return transactionDao.findByAccount(connection, accountId, HISTORY_LIMIT);
        } catch (SQLException exception) {
            throw AtmException.database(exception);
        }
    }

    public BankTransaction deposit(int accountId, BigDecimal amount) throws AtmException {
        return process(accountId, TransactionType.DEPOSIT, amount);
    }

    public BankTransaction withdraw(int accountId, BigDecimal amount) throws AtmException {
        return process(accountId, TransactionType.WITHDRAWAL, amount);
    }

    /**
     * One deposit or withdrawal as one database transaction (unit of work):
     * lock and read the balance, check it, update it, insert the history row, then commit.
     * If any step fails, nothing is saved (rollback).
     */
    private BankTransaction process(int accountId, TransactionType type, BigDecimal amount) throws AtmException {
        validateAmount(amount);
        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // 1. Lock the account row. A second request for this account waits here until we finish.
                BigDecimal balance = accountDao.lockBalance(connection, accountId)
                        .orElseThrow(() -> new AtmException("The account no longer exists."));
                demoPause();

                // 2. Check the balance that is locked now, not a value read earlier in Java.
                BigDecimal newBalance = type == TransactionType.DEPOSIT
                        ? balance.add(amount)
                        : balance.subtract(amount);
                if (newBalance.signum() < 0) {
                    throw new AtmException("Insufficient funds. Your balance is $" + balance.toPlainString()
                            + ", so $" + amount.toPlainString() + " cannot be withdrawn.");
                }

                // 3. and 4. Update the balance and write the history row.
                accountDao.updateBalance(connection, accountId, newBalance);
                long transactionId = transactionDao.insert(connection, accountId, type, amount, newBalance);

                // 5. Save both changes together.
                connection.commit();
                return new BankTransaction(transactionId, LocalDateTime.now(), type, amount, newBalance);
            } catch (AtmException | SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        } catch (SQLException exception) {
            throw AtmException.database(exception);
        }
    }

    /** Waits demo.delay.ms milliseconds (0 by default) so the demo can show the busy state and the lock. */
    private static void demoPause() throws AtmException {
        long millis = DatabaseConnection.demoDelayMillis();
        if (millis > 0) {
            try {
                Thread.sleep(millis);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new AtmException("The operation was cancelled.", exception);
            }
        }
    }
}
