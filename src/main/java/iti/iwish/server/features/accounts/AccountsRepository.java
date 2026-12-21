package iti.iwish.server.features.accounts;

import iti.iwish.server.common.database.Database;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;

public class AccountsRepository {
    record Credentials(Account user, String passwordHash) {
        @Override public String toString() { return "Credentials[redacted]"; }
    }

    public Account create(String username, String email, String displayName, String passwordHash, java.time.LocalDate birthDate) throws SQLException {
        return Database.transaction(connection -> {
            long id;
            try (var query = connection.prepareStatement(
                    "INSERT INTO users(username,email,display_name,password_hash,birth_date) VALUES (?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
                query.setString(1, username); query.setString(2, email);
                query.setString(3, displayName); query.setString(4, passwordHash);
                query.setDate(5, java.sql.Date.valueOf(birthDate));
                query.executeUpdate();
                try (var keys = query.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("Missing generated account ID");
                    id = keys.getLong(1);
                }
            }
            return new Account(Long.toString(id), username, email, displayName);
        });
    }

    Optional<Credentials> credentials(String username) throws SQLException {
        try (var connection = Database.openConnection(); var query = connection.prepareStatement(
                "SELECT id,username,email,display_name,password_hash FROM users WHERE username=?")) {
            query.setString(1, username);
            try (var rows = query.executeQuery()) {
                return rows.next() ? Optional.of(new Credentials(account(rows), rows.getString("password_hash"))) : Optional.empty();
            }
        }
    }

    Optional<Credentials> credentials(Connection connection, String username) throws SQLException {
        try (var query = connection.prepareStatement(
                "SELECT id,username,email,display_name,password_hash FROM users WHERE username=? FOR UPDATE")) {
            query.setString(1, username);
            try (var rows = query.executeQuery()) {
                return rows.next() ? Optional.of(new Credentials(account(rows), rows.getString("password_hash"))) : Optional.empty();
            }
        }
    }

    public Optional<Account> findById(long id) throws SQLException {
        try (var connection = Database.openConnection(); var query = connection.prepareStatement(
                "SELECT id,username,email,display_name FROM users WHERE id=?")) {
            query.setLong(1, id);
            try (var rows = query.executeQuery()) { return rows.next() ? Optional.of(account(rows)) : Optional.empty(); }
        }
    }

    public Optional<Account> findByUsername(String username) throws SQLException {
        try (var connection = Database.openConnection(); var query = connection.prepareStatement(
                "SELECT id,username,email,display_name FROM users WHERE username=?")) {
            query.setString(1, username);
            try (var rows = query.executeQuery()) { return rows.next() ? Optional.of(account(rows)) : Optional.empty(); }
        }
    }

    public boolean emailExists(String email) throws SQLException {
        try (var connection = Database.openConnection(); var query = connection.prepareStatement("SELECT 1 FROM users WHERE email=?")) {
            query.setString(1, email);
            try (var rows = query.executeQuery()) { return rows.next(); }
        }
    }

    private static Account account(ResultSet row) throws SQLException {
        return new Account(Long.toString(row.getLong("id")), row.getString("username"), row.getString("email"), row.getString("display_name"));
    }
}
