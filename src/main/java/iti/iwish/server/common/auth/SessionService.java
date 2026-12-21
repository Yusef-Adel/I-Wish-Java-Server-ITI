package iti.iwish.server.common.auth;

import com.sun.net.httpserver.HttpExchange;
import iti.iwish.server.common.http.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/** Shared authentication boundary for every protected feature; resource IDs never identify the actor. */
public final class SessionService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private SessionService() {}

    public record IssuedSession(String token, Instant expiresAt) {
        @Override public String toString() { return "IssuedSession[redacted]"; }
    }

    public static long requireUser(HttpExchange exchange) throws SQLException {
        return SessionRepository.findUser(hashToken(bearerToken(exchange))).orElseThrow(() -> unauthenticated(exchange));
    }

    public static IssuedSession issue(long userId) throws SQLException {
        return issueToken(userId, null);
    }

    public static IssuedSession issue(Connection connection, long userId) throws SQLException {
        return issueToken(userId, connection);
    }

    private static IssuedSession issueToken(long userId, Connection connection) throws SQLException {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = Instant.now().plus(Duration.ofHours(24));
        if (connection == null) SessionRepository.insert(hashToken(token), userId, expiresAt);
        else SessionRepository.insert(connection, hashToken(token), userId, expiresAt);
        return new IssuedSession(token, expiresAt);
    }

    public static void revoke(HttpExchange exchange) throws SQLException {
        String token = bearerToken(exchange);
        if (SessionRepository.findUser(hashToken(token)).isEmpty()) throw unauthenticated(exchange);
        SessionRepository.delete(hashToken(token));
    }

    private static String bearerToken(HttpExchange exchange) {
        var headers = exchange.getRequestHeaders().get("Authorization");
        if (headers == null || headers.size() != 1 || !headers.getFirst().matches("(?i)Bearer [A-Za-z0-9_-]{43}")) {
            throw unauthenticated(exchange);
        }
        return headers.getFirst().substring(7);
    }

    private static ApiException unauthenticated(HttpExchange exchange) {
        exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
        return new ApiException(401, "UNAUTHENTICATED", "Sign in again to continue.");
    }

    public static byte[] hashToken(String token) {
        try { return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException("SHA-256 unavailable", error); }
    }
}
