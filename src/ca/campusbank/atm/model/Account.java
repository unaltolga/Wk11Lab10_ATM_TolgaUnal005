package ca.campusbank.atm.model;

import java.math.BigDecimal;

/**
 * A fictional bank account as the ATM shows it.
 * The PIN hash is never part of this object, so it can never reach the screen.
 */
public record Account(int accountId, String accountNumber, String customerName, BigDecimal balance) {

    /** Account number with all but the last four digits hidden, e.g. "****0001". */
    public String maskedNumber() {
        int visible = Math.min(4, accountNumber.length());
        return "*".repeat(accountNumber.length() - visible)
                + accountNumber.substring(accountNumber.length() - visible);
    }

    /** Same account with a new balance (records are immutable). */
    public Account withBalance(BigDecimal newBalance) {
        return new Account(accountId, accountNumber, customerName, newBalance);
    }
}
