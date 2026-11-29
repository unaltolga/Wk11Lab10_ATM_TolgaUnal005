package ca.campusbank.atm.dao;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

import ca.campusbank.atm.model.Account;

/**
 * SQL for the accounts table. Every method receives the connection from the service,
 * so several calls can run inside one database transaction.
 */
public class AccountDao {

    private static final String FIND_PIN_HASH =
            "SELECT pin_hash FROM accounts WHERE account_number = ?";
    private static final String FIND_BY_NUMBER =
            "SELECT account_id, account_number, customer_name, balance FROM accounts WHERE account_number = ?";
    private static final String FIND_BY_ID =
            "SELECT account_id, account_number, customer_name, balance FROM accounts WHERE account_id = ?";
    // FOR UPDATE locks the row until commit or rollback: a second ATM request for the same
    // account waits here instead of reading a balance that is about to change.
    private static final String LOCK_BALANCE =
            "SELECT balance FROM accounts WHERE account_id = ? FOR UPDATE";
    private static final String UPDATE_BALANCE =
            "UPDATE accounts SET balance = ? WHERE account_id = ?";

    public Optional<String> findPinHash(Connection connection, String accountNumber) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(FIND_PIN_HASH)) {
            statement.setString(1, accountNumber);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(result.getString("pin_hash")) : Optional.empty();
            }
        }
    }

    public Optional<Account> findByNumber(Connection connection, String accountNumber) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(FIND_BY_NUMBER)) {
            statement.setString(1, accountNumber);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(toAccount(result)) : Optional.empty();
            }
        }
    }

    public Optional<Account> findById(Connection connection, int accountId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(FIND_BY_ID)) {
            statement.setInt(1, accountId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(toAccount(result)) : Optional.empty();
            }
        }
    }

    /** Reads the balance and locks the row (must be called with auto-commit off). */
    public Optional<BigDecimal> lockBalance(Connection connection, int accountId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(LOCK_BALANCE)) {
            statement.setInt(1, accountId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(result.getBigDecimal("balance")) : Optional.empty();
            }
        }
    }

    public void updateBalance(Connection connection, int accountId, BigDecimal newBalance) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(UPDATE_BALANCE)) {
            statement.setBigDecimal(1, newBalance);
            statement.setInt(2, accountId);
            statement.executeUpdate();
        }
    }

    private static Account toAccount(ResultSet result) throws SQLException {
        return new Account(result.getInt("account_id"), result.getString("account_number"),
                result.getString("customer_name"), result.getBigDecimal("balance"));
    }
}
