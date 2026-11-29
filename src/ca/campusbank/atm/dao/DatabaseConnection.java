package ca.campusbank.atm.dao;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Opens JDBC connections to campus_atm_db.
 *
 * The settings come from db.properties in the project folder. That file holds the local MySQL
 * password, so it is ignored by git; db.properties.example shows the keys.
 */
public final class DatabaseConnection {

    private static final String DRIVER = "com.mysql.cj.jdbc.Driver";
    private static final String DEFAULT_URL = "jdbc:mysql://localhost:3306/campus_atm_db?connectTimeout=5000";
    private static final String CONFIG_FILE = System.getProperty("atm.config", "db.properties");
    private static final Properties SETTINGS = loadSettings();

    static {
        try {
            Class.forName(DRIVER);
        } catch (ClassNotFoundException exception) {
            System.err.println("MySQL Connector/J is not on the build path: " + exception.getMessage());
        }
    }

    private DatabaseConnection() {
    }

    /** A new connection. The caller closes it with try-with-resources. */
    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(
                SETTINGS.getProperty("db.url", DEFAULT_URL),
                SETTINGS.getProperty("db.user", "root"),
                SETTINGS.getProperty("db.password", ""));
    }

    /**
     * Extra wait inside each database operation, in milliseconds (demo.delay.ms, default 0).
     * It makes the "Processing" state and the row lock visible during the class demonstration.
     */
    public static long demoDelayMillis() {
        try {
            return Math.max(0, Long.parseLong(SETTINGS.getProperty("demo.delay.ms", "0").trim()));
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private static Properties loadSettings() {
        Properties properties = new Properties();
        try (InputStream input = new FileInputStream(CONFIG_FILE)) {
            properties.load(input);
        } catch (IOException exception) {
            System.err.println(CONFIG_FILE + " not found: copy db.properties.example to db.properties "
                    + "and enter your MySQL user and password.");
        }
        return properties;
    }
}
