package ca.campusbank.atm.dao;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import ca.campusbank.atm.model.BankTransaction;
import ca.campusbank.atm.model.TransactionType;

/** SQL for the transactions table (the transaction history). */
public class TransactionDao {

    private static final String INSERT =
            "INSERT INTO transactions (account_id, transaction_type, amount, balance_after) VALUES (?, ?, ?, ?)";
    // Newest first; the id breaks ties when two rows have the same second.
    private static final String FIND_BY_ACCOUNT =
            "SELECT transaction_id, transaction_time, transaction_type, amount, balance_after "
            + "FROM transactions WHERE account_id = ? "
            + "ORDER BY transaction_time DESC, transaction_id DESC LIMIT ?";

    /** Inserts one history row and returns its generated transaction_id. */
    public long insert(Connection connection, int accountId, TransactionType type, BigDecimal amount,
            BigDecimal balanceAfter) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, accountId);
            statement.setString(2, type.name());
            statement.setBigDecimal(3, amount);
            statement.setBigDecimal(4, balanceAfter);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public List<BankTransaction> findByAccount(Connection connection, int accountId, int limit) throws SQLException {
        List<BankTransaction> rows = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(FIND_BY_ACCOUNT)) {
            statement.setInt(1, accountId);
            statement.setInt(2, limit);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    rows.add(new BankTransaction(
                            result.getLong("transaction_id"),
                            result.getTimestamp("transaction_time").toLocalDateTime(),
                            TransactionType.valueOf(result.getString("transaction_type")),
                            result.getBigDecimal("amount"),
                            result.getBigDecimal("balance_after")));
                }
            }
        }
        return rows;
    }
}
