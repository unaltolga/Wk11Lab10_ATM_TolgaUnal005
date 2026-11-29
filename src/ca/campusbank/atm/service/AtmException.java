package ca.campusbank.atm.service;

/**
 * An error with a message that is safe to show to the ATM user.
 * Technical details (SQL errors) stay in the cause and in the console, not on the screen.
 */
public class AtmException extends Exception {

    private static final long serialVersionUID = 1L;

    public AtmException(String userMessage) {
        super(userMessage);
    }

    public AtmException(String userMessage, Throwable cause) {
        super(userMessage, cause);
    }

    /** Used when MySQL cannot be reached or a query fails. */
    public static AtmException database(Throwable cause) {
        System.err.println("Database error: " + cause);
        return new AtmException("The bank database is not available right now. Please try again later.", cause);
    }
}
