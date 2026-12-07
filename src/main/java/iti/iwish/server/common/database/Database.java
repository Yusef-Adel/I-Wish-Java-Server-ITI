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
        Properties settings = new Properties();
        settings.setProperty("user", user);
        settings.setProperty("password", password);
        settings.setProperty("connectTimeout", "3000");
        settings.setProperty("socketTimeout", "5000");
        return DriverManager.getConnection(System.getenv().getOrDefault("IWISH_DB_URL",
                "jdbc:mysql://localhost:3306/iwish"), settings);
    }
}
