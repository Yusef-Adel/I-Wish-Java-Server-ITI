package iti.iwish.server.common.auth;

import iti.iwish.server.common.database.Database;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.OptionalLong;

final class SessionRepository {
    private SessionRepository() {}

    static void insert(byte[] tokenHash, long userId, Instant expiresAt) throws SQLException {
        try (var connection = Database.openConnection()) { insert(connection, tokenHash, userId, expiresAt); }
    }

    static void insert(Connection connection, byte[] tokenHash, long userId, Instant expiresAt) throws SQLException {
        try (var query = connection.prepareStatement(
                "INSERT INTO sessions(token_hash,user_id,expires_at) VALUES (?,?,?)")) {
            query.setBytes(1, tokenHash); query.setLong(2, userId);
            query.setTimestamp(3, Timestamp.from(expiresAt)); query.executeUpdate();
        }
    }

    static OptionalLong findUser(byte[] tokenHash) throws SQLException {
        try (var connection = Database.openConnection(); var query = connection.prepareStatement(
                "SELECT user_id FROM sessions WHERE token_hash=? AND expires_at>CURRENT_TIMESTAMP(6)")) {
            query.setBytes(1, tokenHash);
            try (var rows = query.executeQuery()) { return rows.next() ? OptionalLong.of(rows.getLong(1)) : OptionalLong.empty(); }
        }
    }

    static void delete(byte[] tokenHash) throws SQLException {
        try (var connection = Database.openConnection(); var query = connection.prepareStatement("DELETE FROM sessions WHERE token_hash=?")) {
            query.setBytes(1, tokenHash); query.executeUpdate();
        }
    }
}
