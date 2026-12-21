package iti.iwish.server.common.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/** Feature repositories use this helper and close each connection with try-with-resources. */
public final class Database {
    private Database() {}

    public static Connection openConnection() throws SQLException {
        String user = System.getenv("IWISH_DB_USER");
        String password = System.getenv("IWISH_DB_PASSWORD");
        if (user == null || user.isBlank() || password == null || password.isBlank()) {
            throw new SQLException("Set IWISH_DB_USER and IWISH_DB_PASSWORD on the server before using database features.");
        }

        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException error) {
            throw new SQLException("MySQL JDBC driver is not available.", error);
        }

        Properties settings = new Properties();
        settings.setProperty("user", user);
        settings.setProperty("password", password);
        settings.setProperty("connectTimeout", "3000");
        settings.setProperty("socketTimeout", "5000");
        settings.setProperty("useServerPrepStmts", "true");
        return DriverManager.getConnection(System.getenv().getOrDefault("IWISH_DB_URL",
                        "jdbc:mysql://localhost:3306/iwish?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true"), settings);
    }

    @FunctionalInterface
    public interface Work<T> { T run(Connection connection) throws SQLException; }

    /** One connection per transaction; repositories must use the supplied connection throughout. */
    public static <T> T transaction(Work<T> work) throws SQLException {
        try (Connection connection = openConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException error) {
                try { connection.rollback(); } 
                catch (SQLException rollbackError) { error.addSuppressed(rollbackError); }
                throw error;
            }
        }
    }
}