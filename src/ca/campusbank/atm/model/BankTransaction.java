package ca.campusbank.atm.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One row of the transactions table: a deposit or a withdrawal. */
public record BankTransaction(long transactionId, LocalDateTime time, TransactionType type,
        BigDecimal amount, BigDecimal balanceAfter) {
}
