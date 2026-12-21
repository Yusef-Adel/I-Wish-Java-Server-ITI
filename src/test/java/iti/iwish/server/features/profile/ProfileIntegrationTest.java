package iti.iwish.server.features.profile;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.Router;
import iti.iwish.server.features.accounts.AccountsController;
import iti.iwish.server.features.accounts.AccountsService;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "IWISH_DB_INTEGRATION", matches = "true")
class ProfileIntegrationTest {
    private static final String OLD = "old-password-123";
    private static final String NEW = "new-password-456";
    private HttpServer server;
    private HttpClient client;
    private URI origin;
    private String username;
    private long id;

    @BeforeEach void start() throws Exception {
        username = "pr_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        Router router = new Router();
        new AccountsController(new AccountsService()).registerRoutes(router);
        new ProfileController().registerRoutes(router);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", router); server.start();
        origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = HttpClient.newHttpClient();
        try (var connection = Database.openConnection();
             var query = connection.prepareStatement(
                 "INSERT INTO users(username,email,display_name,password_hash,birth_date) VALUES (?,?,?,?,NULL)",
                 java.sql.Statement.RETURN_GENERATED_KEYS)) {
            query.setString(1, username);
            query.setString(2, username + "@example.test");
            query.setString(3, "Sara");
            query.setString(4, iti.iwish.server.features.accounts.PasswordHasher.hash(OLD));
            query.executeUpdate();
            try (var keys = query.getGeneratedKeys()) {
                assertTrue(keys.next());
                id = keys.getLong(1);
            }
        }
    }

    @AfterEach void stop() throws Exception {
        if (client != null) client.shutdownNow();
        if (server != null) server.stop(0);
        if (id != 0) try (var connection = Database.openConnection()) {
            try (var query = connection.prepareStatement("DELETE FROM sessions WHERE user_id=?")) {
                query.setLong(1, id); query.executeUpdate();
            }
            try (var query = connection.prepareStatement("DELETE FROM users WHERE id=?")) {
                query.setLong(1, id); query.executeUpdate();
            }
        }
    }

    @Test void profileUpdateAndPhotoAreOwnerOnlyAndPersist() throws Exception {
        String token = login(OLD);
        assertEquals(401, request("GET", "/api/me/profile", null, null).statusCode());
        var initial = request("GET", "/api/me/profile", null, token);
        assertEquals(200, initial.statusCode(), initial.body());
        JsonObject profile = json(initial);
        assertEquals(username, profile.get("username").getAsString());
        assertTrue(profile.get("birthDate").isJsonNull());
        assertEquals(0, profile.get("wishCount").getAsLong());
        assertEquals(0, profile.get("friendCount").getAsLong());
        assertEquals(0, profile.get("giftsChippedInCount").getAsLong());
        assertEquals(404, request("GET", "/api/me/profile/photo", null, token).statusCode());
        assertEquals(400, request("PUT", "/api/me/profile", "{\"displayName\":\"Sara\",\"phone\":null,\"birthDate\":null,\"id\":\"2\"}", token).statusCode());
        var changed = request("PUT", "/api/me/profile", "{\"displayName\":\"  سارة  \",\"phone\":\" +20 100 123 4567 \",\"birthDate\":\"2000-02-29\"}", token);
        assertEquals(200, changed.statusCode(), changed.body());
        assertEquals("سارة", json(changed).get("displayName").getAsString());
        assertEquals("+20 100 123 4567", json(changed).get("phone").getAsString());
        assertEquals("2000-02-29", json(request("GET", "/api/me/profile", null, token)).get("birthDate").getAsString());
        assertEquals(400, request("PUT", "/api/me/profile", "{\"displayName\":\"Sara\",\"phone\":null,\"birthDate\":null}", token).statusCode());
        assertEquals(400, request("PUT", "/api/me/profile", "{\"displayName\":\"Sara\",\"phone\":12,\"birthDate\":\"2000-02-29\"}", token).statusCode());
        var bytes = new ByteArrayOutputStream(); ImageIO.write(new BufferedImage(3, 3, BufferedImage.TYPE_INT_ARGB), "png", bytes);
        String data = Base64.getEncoder().encodeToString(bytes.toByteArray());
        assertEquals(400, request("PUT", "/api/me/profile/photo", "{\"contentType\":\"image/jpeg\",\"data\":\"" + data + "\"}", token).statusCode());
        assertEquals(204, request("PUT", "/api/me/profile/photo", "{\"contentType\":\"image/png\",\"data\":\"" + data + "\"}", token).statusCode());
        assertTrue(json(request("GET", "/api/me/profile", null, token)).get("hasPhoto").getAsBoolean());
        assertEquals("image/png", json(request("GET", "/api/me/profile/photo", null, token)).get("contentType").getAsString());
        assertEquals(401, request("GET", "/api/me/profile/photo", null, null).statusCode());
        assertEquals(204, request("DELETE", "/api/me/profile/photo", null, token).statusCode());
        assertEquals(204, request("DELETE", "/api/me/profile/photo", null, token).statusCode());
        assertEquals(404, request("GET", "/api/me/profile/photo", null, token).statusCode());
    }

    @Test void passwordChangeRevokesEverySessionAndOldLoginFails() throws Exception {
        String first = login(OLD), second = login(OLD);
        assertEquals(400, request("POST", "/api/me/profile/password", "{\"currentPassword\":\"" + OLD + "\",\"newPassword\":\"short\"}", first).statusCode());
        var wrong = request("POST", "/api/me/profile/password", "{\"currentPassword\":\"wrong-password\",\"newPassword\":\"" + NEW + "\"}", first);
        assertEquals(403, wrong.statusCode()); assertTrue(wrong.body().contains("INVALID_CURRENT_PASSWORD"));
        assertEquals(204, request("POST", "/api/me/profile/password", "{\"currentPassword\":\"" + OLD + "\",\"newPassword\":\"" + NEW + "\"}", first).statusCode());
        assertEquals(401, request("GET", "/api/me/profile", null, first).statusCode());
        assertEquals(401, request("GET", "/api/me/profile", null, second).statusCode());
        var oldLogin = request("POST", "/api/sessions", "{\"username\":\"" + username + "\",\"password\":\"" + OLD + "\"}", null);
        assertEquals(401, oldLogin.statusCode());
        assertEquals(200, request("GET", "/api/me/profile", null, login(NEW)).statusCode());
    }

    @Test void photoCheckRejectsEitherHalfNullAndAcceptsValidPhoto() throws Exception {
        try (var connection = Database.openConnection()) {
            try (var update = connection.prepareStatement(
                    "UPDATE users SET profile_photo=?, profile_photo_type=? WHERE id=?")) {
                update.setBytes(1, new byte[] {1});
                update.setNull(2, java.sql.Types.VARCHAR);
                update.setLong(3, id);
                assertThrows(SQLException.class, update::executeUpdate);

                update.setNull(1, java.sql.Types.BLOB);
                update.setString(2, "image/jpeg");
                assertThrows(SQLException.class, update::executeUpdate);

                update.setBytes(1, new byte[] {1});
                update.setString(2, "image/jpeg");
                assertEquals(1, update.executeUpdate());
            }
        }
    }

    @Test void simultaneousOldPasswordLoginCannotLeaveAUsableSession() throws Exception {
        String changeToken = login(OLD);
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var attemptedLogin = pool.submit(() -> {
                gate.await();
                return request("POST", "/api/sessions", "{\"username\":\"" + username + "\",\"password\":\"" + OLD + "\"}", null);
            });
            var change = pool.submit(() -> {
                gate.await();
                return request("POST", "/api/me/profile/password", "{\"currentPassword\":\"" + OLD + "\",\"newPassword\":\"" + NEW + "\"}", changeToken);
            });
            gate.countDown();
            var loginResult = attemptedLogin.get(30, TimeUnit.SECONDS);
            assertEquals(204, change.get(30, TimeUnit.SECONDS).statusCode());
            assertTrue(loginResult.statusCode() == 201 || loginResult.statusCode() == 401, loginResult.body());
            if (loginResult.statusCode() == 201) {
                assertEquals(401, request("GET", "/api/me/profile", null, json(loginResult).get("token").getAsString()).statusCode());
            }
            assertEquals(200, request("GET", "/api/me/profile", null, login(NEW)).statusCode());
        }
    }

    @Test void countsOnlyActiveWishesAcceptedFriendsAndDistinctContributedGifts() throws Exception {
        try (var connection = Database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                long other = insert(connection, "INSERT INTO users(username,email,display_name,password_hash) VALUES (?,?,?,?)",
                        username + "x", username + "x@example.test", "Other", "fixture-hash");
                long list = insert(connection, "INSERT INTO wishlists(owner_id,title,status) VALUES (?,?,?)", id, "List", "ACTIVE");
                long catalog = insert(connection, "INSERT INTO catalog_items(name,price) VALUES (?,?)", "Fixture", java.math.BigDecimal.TEN);
                long active = insert(connection, "INSERT INTO wish_items(wishlist_id,catalog_item_id,target_amount,status) VALUES (?,?,?,?)",
                        list, catalog, java.math.BigDecimal.TEN, "ACTIVE");
                insert(connection, "INSERT INTO wish_items(wishlist_id,catalog_item_id,target_amount,status) VALUES (?,?,?,?)",
                        list, catalog, java.math.BigDecimal.TEN, "REMOVED");
                insert(connection, "INSERT INTO friendships(user_low_id,user_high_id,requested_by,status) VALUES (?,?,?,?)",
                        Math.min(id, other), Math.max(id, other), id, "ACCEPTED");
                long request = insert(connection, "INSERT INTO contribution_requests(contributor_id,idempotency_key,request_hash) VALUES (?,?,?)",
                        id, UUID.randomUUID().toString(), new byte[32]);
                insert(connection, "INSERT INTO contributions(request_id,wish_item_id,amount) VALUES (?,?,?)",
                        request, active, java.math.BigDecimal.ONE);
                long repeatedRequest = insert(connection, "INSERT INTO contribution_requests(contributor_id,idempotency_key,request_hash) VALUES (?,?,?)",
                        id, UUID.randomUUID().toString(), new byte[32]);
                insert(connection, "INSERT INTO contributions(request_id,wish_item_id,amount) VALUES (?,?,?)",
                        repeatedRequest, active, java.math.BigDecimal.ONE);
                Profile profile = new ProfileRepository().get(connection, id);
                assertEquals(1, profile.wishCount());
                assertEquals(1, profile.friendCount());
                assertEquals(1, profile.giftsChippedInCount());
            } finally { connection.rollback(); }
        }
    }

    private static long insert(Connection connection, String sql, Object... args) throws Exception {
        try (var query = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            for (int i = 0; i < args.length; i++) query.setObject(i + 1, args[i]);
            assertEquals(1, query.executeUpdate());
            try (var keys = query.getGeneratedKeys()) { assertTrue(keys.next()); return keys.getLong(1); }
        }
    }

    private String login(String password) throws Exception {
        var result = request("POST", "/api/sessions", "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}", null);
        assertEquals(201, result.statusCode(), result.body());
        return json(result).get("token").getAsString();
    }
    private HttpResponse<String> request(String method, String path, String body, String token) throws Exception {
        var builder = HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(20));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.header("Content-Type", "application/json");
        return client.send(builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
    private static JsonObject json(HttpResponse<String> response) { return JsonParser.parseString(response.body()).getAsJsonObject(); }
}
