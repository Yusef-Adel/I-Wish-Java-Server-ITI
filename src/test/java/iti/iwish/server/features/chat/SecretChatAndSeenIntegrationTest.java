package iti.iwish.server.features.chat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.Router;
import iti.iwish.server.features.chat.ui.ChatController;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Secret chat per wish item (F11) and "Seen" (migration 002) against a real MySQL test database.
 * Opt in with IWISH_DB_INTEGRATION=true; needs schema.sql plus migrations/002_user_birth_date.sql, 003-wish-item-priority.sql and 004_message_seen.sql.
 * Creates fictional users and one wish item, then deletes exactly its own rows.
 */
@EnabledIfEnvironmentVariable(named = "IWISH_DB_INTEGRATION", matches = "true")
class SecretChatAndSeenIntegrationTest {
    private HttpServer server;
    private ExecutorService executor;
    private HttpClient client;
    private URI origin;
    private long owner, sara, omar, laila, catalogItem, wishlist, wishItem;
    private String ownerToken, saraToken, omarToken, lailaToken;
    private final List<Long> users = new ArrayList<>();

    @BeforeEach void start() throws Exception {
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        Database.transaction(db -> {
            owner = user(db, "sw" + unique, "Nour Owner");
            sara = user(db, "ss" + unique, "Sara Test");
            omar = user(db, "so" + unique, "Omar Test");
            laila = user(db, "sl" + unique, "Laila Test");
            friendship(db, owner, sara, "ACCEPTED");
            friendship(db, owner, omar, "ACCEPTED");
            friendship(db, owner, laila, "PENDING");
            catalogItem = insert(db, "INSERT INTO catalog_items(name, price) VALUES ('Test gift', 100.00)");
            wishlist = insert(db, "INSERT INTO wishlists(owner_id) VALUES (" + owner + ")");
            wishItem = insert(db, "INSERT INTO wish_items(wishlist_id, catalog_item_id, target_amount) VALUES ("
                    + wishlist + ", " + catalogItem + ", 100.00)");
            return null;
        });
        ownerToken = SessionService.issue(owner).token();
        saraToken = SessionService.issue(sara).token();
        omarToken = SessionService.issue(omar).token();
        lailaToken = SessionService.issue(laila).token();

        Router router = new Router();
        new ChatController().registerRoutes(router);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);
        server.createContext("/", router);
        server.start();
        origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = HttpClient.newHttpClient();
    }

    @AfterEach void stop() throws Exception {
        client.shutdownNow();
        server.stop(0);
        executor.shutdownNow();
        Database.transaction(db -> {
            String ids = users.stream().map(String::valueOf).collect(Collectors.joining(","));
            try (Statement sql = db.createStatement()) {
                String chats = "SELECT id FROM conversations WHERE wish_item_id=" + wishItem
                        + " OR user_low_id IN (" + ids + ") OR user_high_id IN (" + ids + ")";
                List<Long> conversations = new ArrayList<>();
                try (var rows = sql.executeQuery(chats)) { while (rows.next()) conversations.add(rows.getLong(1)); }
                if (!conversations.isEmpty()) {
                    String list = conversations.stream().map(String::valueOf).collect(Collectors.joining(","));
                    sql.executeUpdate("DELETE FROM messages WHERE conversation_id IN (" + list + ")");
                    sql.executeUpdate("DELETE FROM conversation_members WHERE conversation_id IN (" + list + ")");
                    sql.executeUpdate("DELETE FROM conversations WHERE id IN (" + list + ")");
                }
                sql.executeUpdate("DELETE FROM wish_items WHERE id=" + wishItem);
                sql.executeUpdate("DELETE FROM wishlists WHERE id=" + wishlist);
                sql.executeUpdate("DELETE FROM catalog_items WHERE id=" + catalogItem);
                sql.executeUpdate("DELETE FROM friendships WHERE user_low_id IN (" + ids + ") OR user_high_id IN (" + ids + ")");
                sql.executeUpdate("DELETE FROM users WHERE id IN (" + ids + ")");
            }
            return null;
        });
    }

    @Test void secretChatIsOnePerItemAndHiddenFromTheOwner() throws Exception {
        var created = joinSecret(saraToken, wishItem);
        assertEquals(201, created.statusCode(), created.body());
        JsonObject conversation = json(created);
        String id = conversation.get("id").getAsString();
        assertEquals("SECRET", conversation.get("kind").getAsString());
        assertEquals(Long.toString(wishItem), conversation.get("wishItemId").getAsString());
        assertFalse(conversation.has("friend"), created.body());

        var joined = joinSecret(omarToken, wishItem);
        assertEquals(200, joined.statusCode(), joined.body());
        assertEquals(id, json(joined).get("id").getAsString());
        assertEquals(200, joinSecret(saraToken, wishItem).statusCode(), "joining twice is harmless");

        assertEquals(403, joinSecret(ownerToken, wishItem).statusCode(), "owner");
        assertEquals(403, joinSecret(lailaToken, wishItem).statusCode(), "not the owner's friend");
        assertEquals(404, joinSecret(saraToken, 999_999_999_999L).statusCode(), "unknown item");
        assertEquals(400, post("/api/wish-items/" + wishItem + "/secret-conversation", saraToken, "{\"x\":1}").statusCode());
        assertEquals(404, get("/api/conversations/" + id, ownerToken).statusCode(), "owner can't read it");
        assertEquals(404, get("/api/conversations/" + id + "/messages", lailaToken).statusCode());

        var sent = sendMessage(omarToken, id, "Shall we get this one?");
        assertEquals(201, sent.statusCode(), sent.body());
        var history = json(get("/api/conversations/" + id + "/messages", saraToken));
        assertEquals("Shall we get this one?", history.getAsJsonArray("items").get(0).getAsJsonObject().get("body").getAsString());

        var list = json(get("/api/conversations", saraToken));
        JsonObject listed = list.getAsJsonArray("items").get(0).getAsJsonObject();
        assertEquals(id, listed.get("id").getAsString());
        assertEquals("SECRET", listed.get("kind").getAsString());
        assertEquals(0, json(get("/api/conversations", ownerToken)).getAsJsonArray("items").size());

        update("UPDATE wish_items SET status='REMOVED' WHERE id=" + wishItem);
        assertEquals(404, get("/api/conversations/" + id, saraToken).statusCode(), "removed item");
        assertEquals(0, json(get("/api/conversations", saraToken)).getAsJsonArray("items").size());
    }

    @Test void directConversationJsonHasNoSecretFields() throws Exception {
        var direct = post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + owner + "\"}");
        assertEquals(201, direct.statusCode(), direct.body());
        assertFalse(json(direct).has("wishItemId"), direct.body());
        assertEquals(Long.toString(owner), json(direct).getAsJsonObject("friend").get("id").getAsString());
    }

    @Test void seenShowsWhoReadAndOnlyTheSenderCanAsk() throws Exception {
        String id = json(joinSecret(saraToken, wishItem)).get("id").getAsString();
        joinSecret(omarToken, wishItem);
        String first = json(sendMessage(saraToken, id, "first")).get("id").getAsString();
        String second = json(sendMessage(saraToken, id, "second")).get("id").getAsString();
        String seenPath = "/api/conversations/" + id + "/messages/" + second + "/seen";

        JsonObject before = json(get(seenPath, saraToken));
        assertEquals(0, before.getAsJsonArray("seenBy").size());
        assertEquals(Long.toString(omar), before.getAsJsonArray("notSeenBy").get(0).getAsJsonObject().get("id").getAsString());

        assertEquals(204, markRead(omarToken, id, second).statusCode());
        assertEquals(204, markRead(omarToken, id, first).statusCode(), "older id is accepted but changes nothing");
        JsonObject after = json(get(seenPath, saraToken));
        assertEquals(Long.toString(omar), after.getAsJsonArray("seenBy").get(0).getAsJsonObject().get("id").getAsString());
        assertEquals(0, after.getAsJsonArray("notSeenBy").size());

        assertEquals(403, get(seenPath, omarToken).statusCode(), "only the sender");
        assertEquals(404, get(seenPath, ownerToken).statusCode(), "not a member");
        assertEquals(404, markRead(omarToken, id, "999999999999").statusCode(), "unknown message");
        assertEquals(400, post("/api/conversations/" + id + "/read", omarToken, "{\"lastReadMessageId\":19}").statusCode());
    }

    @Test void simultaneousJoinsMakeOneSecretChatWithBothFriends() throws Exception {
        List<CompletableFuture<HttpResponse<String>>> requests = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            String token = i % 2 == 0 ? saraToken : omarToken;
            requests.add(client.sendAsync(request("POST", "/api/wish-items/" + wishItem + "/secret-conversation", token, "{}"),
                    HttpResponse.BodyHandlers.ofString()));
        }
        CompletableFuture.allOf(requests.toArray(CompletableFuture[]::new)).get(30, TimeUnit.SECONDS);
        List<Integer> statuses = requests.stream().map(r -> r.join().statusCode()).sorted().toList();
        assertEquals(List.of(200, 200, 200, 200, 200, 201), statuses,
                requests.stream().map(r -> r.join().body()).toList().toString());
        Set<String> ids = requests.stream().map(r -> json(r.join()).get("id").getAsString()).collect(Collectors.toSet());
        assertEquals(1, ids.size());
        assertEquals(2, count("SELECT COUNT(*) FROM conversation_members WHERE conversation_id=" + ids.iterator().next()));
    }

    @Test void listShowsBothKindsInIdOrderWithTheirOwnFields() throws Exception {
        String direct = json(post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + owner + "\"}")).get("id").getAsString();
        String secret = json(joinSecret(saraToken, wishItem)).get("id").getAsString();
        var items = json(get("/api/conversations", saraToken)).getAsJsonArray("items");
        assertEquals(2, items.size());
        JsonObject first = items.get(0).getAsJsonObject();
        JsonObject second = items.get(1).getAsJsonObject();
        assertEquals(List.of(direct, secret), List.of(first.get("id").getAsString(), second.get("id").getAsString()));
        assertEquals("DIRECT", first.get("kind").getAsString());
        assertEquals("Nour Owner", first.getAsJsonObject("friend").get("displayName").getAsString());
        assertFalse(first.has("wishItemId"));
        assertEquals("SECRET", second.get("kind").getAsString());
        assertEquals(Long.toString(wishItem), second.get("wishItemId").getAsString());
        assertFalse(second.has("friend"));

        var firstPage = json(get("/api/conversations?limit=1", saraToken));
        assertEquals(direct, firstPage.get("nextAfterId").getAsString());
        var secondPage = json(get("/api/conversations?afterId=" + direct + "&limit=1", saraToken));
        assertEquals(secret, secondPage.getAsJsonArray("items").get(0).getAsJsonObject().get("id").getAsString());
        assertTrue(secondPage.get("nextAfterId").isJsonNull());
    }

    @Test void unfriendingTheOwnerLocksTheSecretChatButKeepsHistory() throws Exception {
        String id = json(joinSecret(saraToken, wishItem)).get("id").getAsString();
        assertEquals(201, sendMessage(saraToken, id, "kept").statusCode());
        update("UPDATE friendships SET status='REMOVED' WHERE user_low_id=" + Math.min(owner, sara)
                + " AND user_high_id=" + Math.max(owner, sara));
        assertEquals(403, get("/api/conversations/" + id + "/messages", saraToken).statusCode());
        assertEquals(403, sendMessage(saraToken, id, "blocked").statusCode());
        assertEquals(403, joinSecret(saraToken, wishItem).statusCode());
        assertEquals(0, json(get("/api/conversations", saraToken)).getAsJsonArray("items").size());
        assertEquals(1, count("SELECT COUNT(*) FROM messages WHERE conversation_id=" + id), "history kept");

        update("UPDATE friendships SET status='ACCEPTED' WHERE user_low_id=" + Math.min(owner, sara)
                + " AND user_high_id=" + Math.max(owner, sara));
        assertEquals(200, get("/api/conversations/" + id + "/messages", saraToken).statusCode(), "re-friending restores access");
    }

    @Test void readAndSeenWorkInDirectChats() throws Exception {
        String id = json(post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + owner + "\"}")).get("id").getAsString();
        String message = json(sendMessage(saraToken, id, "hi")).get("id").getAsString();
        String seenPath = "/api/conversations/" + id + "/messages/" + message + "/seen";
        assertEquals(1, json(get(seenPath, saraToken)).getAsJsonArray("notSeenBy").size());
        assertEquals(204, markRead(ownerToken, id, message).statusCode());
        assertEquals("Nour Owner", json(get(seenPath, saraToken)).getAsJsonArray("seenBy").get(0).getAsJsonObject()
                .get("displayName").getAsString());
        assertEquals(403, get(seenPath, ownerToken).statusCode(), "only the sender");
        assertEquals(400, get(seenPath + "?x=1", saraToken).statusCode());
    }

    private HttpResponse<String> joinSecret(String token, long itemId) throws Exception {
        return post("/api/wish-items/" + itemId + "/secret-conversation", token, "{}");
    }

    private HttpResponse<String> sendMessage(String token, String conversationId, String body) throws Exception {
        return post("/api/conversations/" + conversationId + "/messages", token,
                "{\"clientMessageId\":\"" + UUID.randomUUID() + "\",\"body\":\"" + body + "\"}");
    }

    private HttpResponse<String> markRead(String token, String conversationId, String messageId) throws Exception {
        return post("/api/conversations/" + conversationId + "/read", token, "{\"lastReadMessageId\":\"" + messageId + "\"}");
    }

    private long user(Connection db, String username, String displayName) throws SQLException {
        long id = insert(db, "INSERT INTO users(username,email,display_name,password_hash,birth_date) VALUES ('"
                + username + "','" + username + "@example.test','" + displayName + "','NOT_A_USABLE_LOGIN_HASH','2000-02-29')");
        users.add(id);
        return id;
    }

    private static void friendship(Connection db, long a, long b, String status) throws SQLException {
        insert(db, "INSERT INTO friendships(user_low_id,user_high_id,requested_by,status) VALUES ("
                + Math.min(a, b) + "," + Math.max(a, b) + "," + a + ",'" + status + "')");
    }

    private static long insert(Connection db, String sql) throws SQLException {
        try (Statement statement = db.createStatement()) {
            statement.executeUpdate(sql, Statement.RETURN_GENERATED_KEYS);
            try (var keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private static int count(String sql) throws SQLException {
        try (var db = Database.openConnection(); Statement statement = db.createStatement(); var rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getInt(1);
        }
    }

    private static void update(String sql) throws SQLException {
        try (var db = Database.openConnection(); Statement statement = db.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private HttpRequest request(String method, String path, String token, String body) {
        var request = HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token);
        if (body != null) request.header("Content-Type", "application/json");
        return request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build();
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return client.send(request("GET", path, token, null), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String token, String body) throws Exception {
        return client.send(request("POST", path, token, body), HttpResponse.BodyHandlers.ofString());
    }

    private static JsonObject json(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }
}
