package iti.iwish.server.features.friends;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.Router;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.sql.*;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "IWISH_DB_INTEGRATION", matches = "true")
class FriendsBirthdayPrivacyIntegrationTest {
    @Test void friendListAndSearchExposeCountdownOnlyForAcceptedFriends() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        long[] users = new long[6]; HttpServer server = null; ExecutorService executor = null;
        try {
            Database.transaction(db -> {
                for (int i = 0; i < users.length; i++) {
                    Object birthday = i == 2 ? null : Date.valueOf(i == 1 ? LocalDate.now() : LocalDate.of(1984, 12, 20));
                    users[i] = insert(db, "INSERT INTO users(username,email,display_name,password_hash,birth_date) VALUES (?,?,?,'NO_LOGIN_HASH',?)",
                            "bd" + suffix + i, "bd" + suffix + i + "@example.test", "Birthday " + i, birthday);
                }
                friendship(db, users[0], users[1], "ACCEPTED", users[0]);
                friendship(db, users[0], users[2], "ACCEPTED", users[0]);
                friendship(db, users[0], users[3], "PENDING", users[0]);
                friendship(db, users[0], users[4], "PENDING", users[4]);
                friendship(db, users[0], users[5], "REMOVED", users[0]); return null;
            });
            Router router = new Router(); new FriendsController(new FriendsService()).registerRoutes(router);
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            executor = Executors.newVirtualThreadPerTaskExecutor(); server.setExecutor(executor); server.createContext("/", router); server.start();
            URI origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort()); String token = SessionService.issue(users[0]).token();
            try (HttpClient client = HttpClient.newHttpClient()) {
                var friends = request(client, origin, "/api/friends", token); assertEquals(200, friends.statusCode(), friends.body());
                var friendPage = JsonParser.parseString(friends.body()).getAsJsonObject();
                var friendItems = friendPage.getAsJsonArray("items"); assertEquals(2, friendItems.size());
                var accepted = friendItems.get(0).getAsJsonObject().getAsJsonObject("friend");
                assertEquals(0, accepted.get("daysUntilBirthday").getAsInt());
                var legacy = friendItems.get(1).getAsJsonObject().getAsJsonObject("friend"); assertTrue(legacy.get("daysUntilBirthday").isJsonNull());
                assertNoBirthdayDate(friends.body());
                var search = request(client, origin, "/api/friends/search?search=bd" + suffix, token); assertEquals(200, search.statusCode(), search.body());
                var results = JsonParser.parseString(search.body()).getAsJsonArray(); assertEquals(5, results.size());
                for (var result : results) {
                    var user = result.getAsJsonObject().getAsJsonObject("user"); var count = user.get("daysUntilBirthday");
                    if (user.get("username").getAsString().equals("bd" + suffix + "1")) assertEquals(0, count.getAsInt());
                    else assertTrue(count.isJsonNull(), "non accepted friend must not receive countdown");
                }
                assertNoBirthdayDate(search.body());
            }
        } finally {
            if (server != null) server.stop(0); if (executor != null) executor.shutdownNow();
            Database.transaction(db -> {
                for (int i = 1; i < users.length; i++) try (var q = db.prepareStatement("DELETE FROM friendships WHERE user_low_id=? AND user_high_id=?")) {
                    q.setLong(1, Math.min(users[0], users[i])); q.setLong(2, Math.max(users[0], users[i])); q.executeUpdate();
                }
                for (long user : users) if (user > 0) try (var q = db.prepareStatement("DELETE FROM users WHERE id=?")) { q.setLong(1, user); q.executeUpdate(); }
                return null;
            });
        }
    }

    private static void assertNoBirthdayDate(String body) {
        assertFalse(body.contains("birthDate")); assertFalse(body.contains("birth_date")); assertFalse(body.contains("1984"));
    }
    private static HttpResponse<String> request(HttpClient client, URI origin, String path, String token) throws Exception {
        return client.send(HttpRequest.newBuilder(origin.resolve(path)).header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.ofString());
    }
    private static long insert(Connection db, String sql, Object... values) throws SQLException {
        try (var q = db.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            for (int i = 0; i < values.length; i++) q.setObject(i + 1, values[i]); q.executeUpdate();
            try (var keys = q.getGeneratedKeys()) { keys.next(); return keys.getLong(1); }
        }
    }
    private static void friendship(Connection db, long a, long b, String status, long requester) throws SQLException {
        try (var q = db.prepareStatement("INSERT INTO friendships(user_low_id,user_high_id,requested_by,status) VALUES (?,?,?,?)")) {
            q.setLong(1, Math.min(a, b)); q.setLong(2, Math.max(a, b)); q.setLong(3, requester); q.setString(4, status); q.executeUpdate();
        }
    }
}
