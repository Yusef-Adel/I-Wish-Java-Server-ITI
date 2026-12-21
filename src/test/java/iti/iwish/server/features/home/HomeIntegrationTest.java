package iti.iwish.server.features.home;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.Router;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "IWISH_DB_INTEGRATION", matches = "true")
class HomeIntegrationTest {
    private record Fixture(long actor, long friend, long removed, long emptyUser, long nullBirthdayFriend, long ownList, long friendList,
                           long removedList, long catalog, long ownWish, long friendWish, long removedWish,
                           long request, long secondRequest, long removedRequest, long ownWishRequest,
                           long direct, long secret, long thirdPartyDirect) {}

    @Test void countsFundingPrivacySearchAndAuth() throws Exception {
        Fixture f = fixture();
        String token = SessionService.issue(f.actor()).token();
        Router router = new Router(); new HomeController().registerRoutes(router);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", router); server.start();
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        try (HttpClient http = HttpClient.newHttpClient()) {
            assertEquals(401, get(http, base, "/api/me/home", null).statusCode());
            assertEquals(405, http.send(HttpRequest.newBuilder(base.resolve("/api/me/home"))
                    .header("Authorization", "Bearer " + token).POST(HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.ofString()).statusCode());
            assertEquals(400, get(http, base, "/api/me/home?q=x&q=y", token).statusCode());
            var response = get(http, base, "/api/me/home", token);
            assertEquals(200, response.statusCode(), response.body());
            var home = JsonParser.parseString(response.body()).getAsJsonObject();
            assertEquals(1, home.get("wishCount").getAsInt());
            assertEquals(1, home.get("upcomingBirthdayCount").getAsInt());
            assertEquals(1, home.get("giftsInProgressCount").getAsInt());
            assertEquals(1, home.getAsJsonArray("birthdays").size());
            assertEquals(1, home.getAsJsonArray("giftsInProgress").size());
            var gift = home.getAsJsonArray("giftsInProgress").get(0).getAsJsonObject();
            assertEquals("40.00", gift.get("fundedAmount").getAsString());
            assertEquals("100.00", gift.get("targetAmount").getAsString());
            assertEquals("EGP", gift.get("currency").getAsString());
            assertTrue(gift.get("imageUrl").isJsonNull());
            assertFalse(response.body().contains("Secret private message"));
            assertFalse(response.body().contains("Third party message"));
            assertFalse(response.body().contains("Removed Friend"));
            assertEquals(1, home.getAsJsonArray("recentActivity").asList().stream()
                    .filter(event -> event.getAsJsonObject().get("kind").getAsString().equals("DIRECT_MESSAGE")).count());
            assertEquals(3, home.getAsJsonArray("recentActivity").asList().stream()
                    .filter(event -> event.getAsJsonObject().get("kind").getAsString().equals("CONTRIBUTION")).count());
            assertEquals(0, home.getAsJsonArray("searchResults").size());
            var searched = JsonParser.parseString(get(http, base, "/api/me/home?q=%25", token).body()).getAsJsonObject();
            assertEquals(0, searched.getAsJsonArray("searchResults").size());
            searched = JsonParser.parseString(get(http, base, "/api/me/home?q=Camera", token).body()).getAsJsonObject();
            assertEquals(1, searched.getAsJsonArray("searchResults").size());
            assertEquals("WISH", searched.getAsJsonArray("searchResults").get(0).getAsJsonObject().get("kind").getAsString());
            searched = JsonParser.parseString(get(http, base, "/api/me/home?q=Friend", token).body()).getAsJsonObject();
            assertEquals(1, searched.getAsJsonArray("searchResults").size());
            assertEquals("FRIEND", searched.getAsJsonArray("searchResults").get(0).getAsJsonObject().get("kind").getAsString());
            // A user with no list, friends, messages or contributions receives a real empty state.
            String emptyToken = SessionService.issue(f.emptyUser()).token();
            var empty = JsonParser.parseString(get(http, base, "/api/me/home", emptyToken).body()).getAsJsonObject();
            assertEquals(0, empty.get("wishCount").getAsInt());
            assertEquals(0, empty.get("giftsInProgressCount").getAsInt());
        } finally {
            server.stop(0); ((java.util.concurrent.ExecutorService) server.getExecutor()).shutdownNow();
            cleanup(f);
        }
    }

    private static HttpResponse<String> get(HttpClient http, URI base, String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(base.resolve(path));
        if (token != null) request.header("Authorization", "Bearer " + token);
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Fixture fixture() throws SQLException {
        return Database.transaction(db -> {
            String salt = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            long actor = insert(db, "INSERT INTO users(username,email,display_name,password_hash) VALUES (?,?,?,'TEST_ONLY')",
                    "ha" + salt, "ha" + salt + "@example.test", "Actor");
            long friend = insert(db, "INSERT INTO users(username,email,display_name,birth_date,password_hash) VALUES (?,?,?,?,'TEST_ONLY')",
                    "hf" + salt, "hf" + salt + "@example.test", "Current Friend", java.sql.Date.valueOf(LocalDate.now().plusDays(5).minusYears(20)));
            long removed = insert(db, "INSERT INTO users(username,email,display_name,password_hash) VALUES (?,?,?,'TEST_ONLY')",
                    "hr" + salt, "hr" + salt + "@example.test", "Removed Friend");
            long emptyUser = insert(db, "INSERT INTO users(username,email,display_name,password_hash) VALUES (?,?,?,'TEST_ONLY')",
                    "he" + salt, "he" + salt + "@example.test", "Empty User");
            long nullBirthdayFriend = insert(db, "INSERT INTO users(username,email,display_name,password_hash) VALUES (?,?,?,'TEST_ONLY')",
                    "hn" + salt, "hn" + salt + "@example.test", "Birthday Missing");
            insert(db, "INSERT INTO friendships(user_low_id,user_high_id,requested_by,status) VALUES (?,?,?,'ACCEPTED')",
                    Math.min(actor, friend), Math.max(actor, friend), actor);
            insert(db, "INSERT INTO friendships(user_low_id,user_high_id,requested_by,status) VALUES (?,?,?,'REMOVED')",
                    Math.min(actor, removed), Math.max(actor, removed), actor);
            insert(db, "INSERT INTO friendships(user_low_id,user_high_id,requested_by,status) VALUES (?,?,?,'ACCEPTED')",
                    Math.min(actor, nullBirthdayFriend), Math.max(actor, nullBirthdayFriend), actor);
            long ownList = insert(db, "INSERT INTO wishlists(owner_id) VALUES (?)", actor);
            long friendList = insert(db, "INSERT INTO wishlists(owner_id) VALUES (?)", friend);
            long removedList = insert(db, "INSERT INTO wishlists(owner_id) VALUES (?)", removed);
            long catalog = insert(db, "INSERT INTO catalog_items(name,price) VALUES ('Camera',100.00)");
            long ownWish = insert(db, "INSERT INTO wish_items(wishlist_id,catalog_item_id,target_amount) VALUES (?,?,100.00)", ownList, catalog);
            long friendWish = insert(db, "INSERT INTO wish_items(wishlist_id,catalog_item_id,target_amount) VALUES (?,?,100.00)", friendList, catalog);
            long removedWish = insert(db, "INSERT INTO wish_items(wishlist_id,catalog_item_id,target_amount) VALUES (?,?,100.00)", removedList, catalog);
            long request = insert(db, "INSERT INTO contribution_requests(contributor_id,idempotency_key,request_hash) VALUES (?,?,UNHEX(SHA2('fixture',256)))", actor, salt + "-1");
            insert(db, "INSERT INTO contributions(request_id,wish_item_id,amount) VALUES (?,?,25.00)", request, friendWish);
            long secondRequest = insert(db, "INSERT INTO contribution_requests(contributor_id,idempotency_key,request_hash) VALUES (?,?,UNHEX(SHA2('fixture',256)))", actor, salt + "-2");
            insert(db, "INSERT INTO contributions(request_id,wish_item_id,amount) VALUES (?,?,15.00)", secondRequest, friendWish);
            long removedRequest = insert(db, "INSERT INTO contribution_requests(contributor_id,idempotency_key,request_hash) VALUES (?,?,UNHEX(SHA2('fixture',256)))", actor, salt + "-3");
            insert(db, "INSERT INTO contributions(request_id,wish_item_id,amount) VALUES (?,?,10.00)", removedRequest, removedWish);
            long ownWishRequest = insert(db, "INSERT INTO contribution_requests(contributor_id,idempotency_key,request_hash) VALUES (?,?,UNHEX(SHA2('fixture',256)))", friend, salt + "-3");
            insert(db, "INSERT INTO contributions(request_id,wish_item_id,amount) VALUES (?,?,30.00)", ownWishRequest, ownWish);
            long direct = insert(db, "INSERT INTO conversations(kind,user_low_id,user_high_id) VALUES ('DIRECT',?,?)", Math.min(actor, friend), Math.max(actor, friend));
            exec(db, "INSERT INTO conversation_members(conversation_id,user_id) VALUES (?,?)", direct, actor);
            exec(db, "INSERT INTO conversation_members(conversation_id,user_id) VALUES (?,?)", direct, friend);
            insert(db, "INSERT INTO messages(conversation_id,sender_id,client_message_id,body) VALUES (?,?,?,?)", direct, friend, salt + "-1", "Hello from friend");
            long secret = insert(db, "INSERT INTO conversations(kind,wish_item_id) VALUES ('SECRET',?)", friendWish);
            exec(db, "INSERT INTO conversation_members(conversation_id,user_id) VALUES (?,?)", secret, actor);
            exec(db, "INSERT INTO conversation_members(conversation_id,user_id) VALUES (?,?)", secret, removed);
            insert(db, "INSERT INTO messages(conversation_id,sender_id,client_message_id,body) VALUES (?,?,?,?)", secret, removed, salt + "-2", "Secret private message");
            insert(db, "INSERT INTO friendships(user_low_id,user_high_id,requested_by,status) VALUES (?,?,?,'ACCEPTED')",
                    Math.min(friend, removed), Math.max(friend, removed), friend);
            long thirdPartyDirect = insert(db, "INSERT INTO conversations(kind,user_low_id,user_high_id) VALUES ('DIRECT',?,?)", Math.min(friend, removed), Math.max(friend, removed));
            exec(db, "INSERT INTO conversation_members(conversation_id,user_id) VALUES (?,?)", thirdPartyDirect, friend);
            exec(db, "INSERT INTO conversation_members(conversation_id,user_id) VALUES (?,?)", thirdPartyDirect, removed);
            insert(db, "INSERT INTO messages(conversation_id,sender_id,client_message_id,body) VALUES (?,?,?,?)", thirdPartyDirect, friend, salt + "-4", "Third party message");
            return new Fixture(actor, friend, removed, emptyUser, nullBirthdayFriend, ownList, friendList, removedList, catalog, ownWish, friendWish,
                    removedWish, request, secondRequest, removedRequest, ownWishRequest, direct, secret, thirdPartyDirect);
        });
    }

    private static void cleanup(Fixture f) throws SQLException {
        Database.transaction(db -> {
            exec(db, "DELETE FROM messages WHERE conversation_id IN (?,?,?)", f.direct(), f.secret(), f.thirdPartyDirect());
            exec(db, "DELETE FROM conversation_members WHERE conversation_id IN (?,?,?)", f.direct(), f.secret(), f.thirdPartyDirect());
            exec(db, "DELETE FROM conversations WHERE id IN (?,?,?)", f.direct(), f.secret(), f.thirdPartyDirect());
            exec(db, "DELETE FROM contributions WHERE request_id IN (?,?,?,?)", f.request(), f.secondRequest(), f.removedRequest(), f.ownWishRequest());
            exec(db, "DELETE FROM contribution_requests WHERE id IN (?,?,?,?)", f.request(), f.secondRequest(), f.removedRequest(), f.ownWishRequest());
            exec(db, "DELETE FROM wish_items WHERE id IN (?,?,?)", f.ownWish(), f.friendWish(), f.removedWish());
            exec(db, "DELETE FROM wishlists WHERE id IN (?,?,?)", f.ownList(), f.friendList(), f.removedList());
            exec(db, "DELETE FROM catalog_items WHERE id=?", f.catalog());
            exec(db, "DELETE FROM friendships WHERE (user_low_id IN (?,?,?,?) OR user_high_id IN (?,?,?,?))",
                    f.actor(), f.friend(), f.removed(), f.nullBirthdayFriend(),
                    f.actor(), f.friend(), f.removed(), f.nullBirthdayFriend());
            exec(db, "DELETE FROM sessions WHERE user_id IN (?,?,?,?,?)", f.actor(), f.friend(), f.removed(), f.emptyUser(), f.nullBirthdayFriend());
            exec(db, "DELETE FROM users WHERE id IN (?,?,?,?,?)", f.actor(), f.friend(), f.removed(), f.emptyUser(), f.nullBirthdayFriend());
            return null;
        });
    }

    private static long insert(Connection db, String sql, Object... values) throws SQLException {
        try (var q = db.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            for (int i = 0; i < values.length; i++) q.setObject(i + 1, values[i]);
            q.executeUpdate();
            try (var keys = q.getGeneratedKeys()) { keys.next(); return keys.getLong(1); }
        }
    }

    private static void exec(Connection db, String sql, Object... values) throws SQLException {
        try (var q = db.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) q.setObject(i + 1, values[i]);
            q.executeUpdate();
        }
    }
}
