package ca.campusbank.atm.controller;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;

/** Formats BigDecimal amounts as Canadian dollars, e.g. $1,250.00. */
public final class Money {

    private Money() {
    }

    public static String format(BigDecimal amount) {
        NumberFormat format = NumberFormat.getCurrencyInstance(Locale.CANADA);
        return format.format(amount);
    }
}
