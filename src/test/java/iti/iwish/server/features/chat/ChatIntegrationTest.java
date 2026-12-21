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
 * Real HTTP + MySQL checks for direct chat. Uses real hashed sessions (SessionService.issue) and random
 * fictional users/friendships, then deletes exactly its own rows. Never point at real user data.
 */
@EnabledIfEnvironmentVariable(named = "IWISH_DB_INTEGRATION", matches = "true")
class ChatIntegrationTest {
    private HttpServer server;
    private ExecutorService executor;
    private HttpClient client;
    private URI origin;
    private long sara, omar, laila, karim;
    private String saraToken, omarToken, lailaToken, karimToken;
    private final List<Long> users = new ArrayList<>();

    @BeforeEach void start() throws Exception {
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        Database.transaction(db -> {
            sara = user(db, "cs" + unique, "Sara Test");
            omar = user(db, "co" + unique, "Omar Test");
            laila = user(db, "cl" + unique, "Laila Test");
            karim = user(db, "ck" + unique, "Karim Test");
            friendship(db, sara, omar, "ACCEPTED");
            friendship(db, sara, laila, "PENDING");
            friendship(db, sara, karim, "ACCEPTED");
            return null;
        });
        saraToken = SessionService.issue(sara).token();
        omarToken = SessionService.issue(omar).token();
        lailaToken = SessionService.issue(laila).token();
        karimToken = SessionService.issue(karim).token();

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
            if (ids.isEmpty()) return null;
            List<Long> conversations = new ArrayList<>();
            try (Statement sql = db.createStatement(); var rows = sql.executeQuery(
                    "SELECT DISTINCT conversation_id FROM conversation_members WHERE user_id IN (" + ids + ")")) {
                while (rows.next()) conversations.add(rows.getLong(1));
            }
            try (Statement sql = db.createStatement()) {
                // Delete in FK order: messages, members, conversations, friendships, users (sessions cascade).
                if (!conversations.isEmpty()) {
                    String chats = conversations.stream().map(String::valueOf).collect(Collectors.joining(","));
                    sql.executeUpdate("DELETE FROM messages WHERE conversation_id IN (" + chats + ")");
                    sql.executeUpdate("DELETE FROM conversation_members WHERE conversation_id IN (" + chats + ")");
                    sql.executeUpdate("DELETE FROM conversations WHERE id IN (" + chats + ")");
                }
                sql.executeUpdate("DELETE FROM friendships WHERE user_low_id IN (" + ids + ") OR user_high_id IN (" + ids + ")");
                sql.executeUpdate("DELETE FROM users WHERE id IN (" + ids + ")");
            }
            return null;
        });
    }

    @Test void openingIsIdempotentForBothFriendsAndOnlyForAcceptedFriends() throws Exception {
        var first = post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + omar + "\"}");
        assertEquals(201, first.statusCode(), first.body());
        JsonObject conversation = json(first);
        String id = conversation.get("id").getAsString();
        assertEquals("DIRECT", conversation.get("kind").getAsString());
        assertEquals(Long.toString(omar), conversation.getAsJsonObject("friend").get("id").getAsString());
        assertEquals("Omar Test", conversation.getAsJsonObject("friend").get("displayName").getAsString());
        assertFalse(first.body().contains("email"));
        assertEquals("/api/conversations/" + id, first.headers().firstValue("Location").orElseThrow());

        var again = post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + omar + "\"}");
        assertEquals(200, again.statusCode());
        assertEquals(id, json(again).get("id").getAsString());
        var fromOmar = post("/api/conversations/direct", omarToken, "{\"friendUserId\":\"" + sara + "\"}");
        assertEquals(200, fromOmar.statusCode());
        assertEquals(id, json(fromOmar).get("id").getAsString());
        assertEquals(Long.toString(sara), json(fromOmar).getAsJsonObject("friend").get("id").getAsString());

        assertEquals(403, post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + laila + "\"}").statusCode(), "pending");
        assertEquals(403, post("/api/conversations/direct", lailaToken, "{\"friendUserId\":\"" + omar + "\"}").statusCode(), "strangers");
        assertEquals(403, post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"999999999999\"}").statusCode(), "unknown user");
        assertEquals(400, post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + sara + "\"}").statusCode(), "self");
        for (String invalid : new String[]{"{}", "{\"friendUserId\":" + omar + "}", "{\"friendUserId\":\"0\"}",
                "{\"friendUserId\":\"99999999999999999999\"}", "{\"friendUserId\":\"" + omar + "\",\"userId\":\"1\"}"}) {
            assertEquals(400, post("/api/conversations/direct", saraToken, invalid).statusCode(), invalid);
        }
        assertEquals(400, post("/api/conversations/direct?x=1", saraToken, "{\"friendUserId\":\"" + omar + "\"}").statusCode());
    }

    @Test void simultaneousOpensCreateOneConversationWithExactlyThePair() throws Exception {
        List<CompletableFuture<HttpResponse<String>>> requests = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            boolean fromSara = i % 2 == 0;
            requests.add(client.sendAsync(request("POST", "/api/conversations/direct", fromSara ? saraToken : karimToken,
                    "{\"friendUserId\":\"" + (fromSara ? karim : sara) + "\"}"), HttpResponse.BodyHandlers.ofString()));
        }
        CompletableFuture.allOf(requests.toArray(CompletableFuture[]::new)).get(30, TimeUnit.SECONDS);
        var statuses = requests.stream().map(r -> r.join().statusCode()).sorted().toList();
        assertEquals(List.of(200, 200, 200, 200, 200, 201), statuses, requests.stream().map(r -> r.join().body()).toList().toString());
        Set<String> ids = requests.stream().map(r -> json(r.join()).get("id").getAsString()).collect(Collectors.toSet());
        assertEquals(1, ids.size());
        try (var db = Database.openConnection(); var query = db.prepareStatement(
                "SELECT COUNT(*), GROUP_CONCAT(user_id ORDER BY user_id) FROM conversation_members WHERE conversation_id=?")) {
            query.setLong(1, Long.parseLong(ids.iterator().next()));
            try (var rows = query.executeQuery()) {
                assertTrue(rows.next());
                assertEquals(2, rows.getInt(1));
                assertEquals(Math.min(sara, karim) + "," + Math.max(sara, karim), rows.getString(2));
            }
        }
    }

    @Test void messagesAreSavedIdempotentPagedAndPrivate() throws Exception {
        String id = json(post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + omar + "\"}")).get("id").getAsString();
        String messages = "/api/conversations/" + id + "/messages";

        var sent = post(messages, saraToken, "{\"clientMessageId\":\"m-1\",\"body\":\"  Shall we get this one? 🎁  \"}");
        assertEquals(201, sent.statusCode(), sent.body());
        JsonObject message = json(sent);
        String messageId = message.get("id").getAsString();
        assertEquals("Shall we get this one? 🎁", message.get("body").getAsString());
        assertEquals(id, message.get("conversationId").getAsString());
        assertEquals(Long.toString(sara), message.getAsJsonObject("sender").get("id").getAsString());
        assertTrue(message.get("createdAt").getAsString().endsWith("Z"));
        assertEquals(messages + "/" + messageId, sent.headers().firstValue("Location").orElseThrow());

        var retry = post(messages, saraToken, "{\"clientMessageId\":\"m-1\",\"body\":\"Shall we get this one? 🎁\"}");
        assertEquals(200, retry.statusCode());
        assertEquals(messageId, json(retry).get("id").getAsString());
        var conflict = post(messages, saraToken, "{\"clientMessageId\":\"m-1\",\"body\":\"Something else\"}");
        assertEquals(409, conflict.statusCode());
        assertTrue(conflict.body().contains("IDEMPOTENCY_CONFLICT"));
        // The same clientMessageId from the other member is a different message.
        assertEquals(201, post(messages, omarToken, "{\"clientMessageId\":\"m-1\",\"body\":\"Yes, let's split it.\"}").statusCode());
        assertEquals(201, post(messages, saraToken, "{\"clientMessageId\":\"m-2\",\"body\":\"" + "🎉".repeat(2000) + "\"}").statusCode());

        for (String invalid : new String[]{"{\"clientMessageId\":\"m-3\",\"body\":\"   \"}",
                "{\"clientMessageId\":\"m-3\",\"body\":\"" + "x".repeat(2001) + "\"}",
                "{\"clientMessageId\":\"bad id!\",\"body\":\"hi\"}", "{\"clientMessageId\":\"m-3\",\"body\":5}",
                "{\"clientMessageId\":\"m-3\",\"body\":\"hi\",\"senderId\":\"" + omar + "\"}"}) {
            assertEquals(400, post(messages, saraToken, invalid).statusCode(), invalid);
        }

        var all = get(messages, omarToken);
        assertEquals(200, all.statusCode());
        var items = json(all).getAsJsonArray("items");
        assertEquals(3, items.size());
        assertTrue(json(all).get("nextAfterId").isJsonNull());
        var firstPage = json(get(messages + "?limit=2", omarToken));
        assertEquals(2, firstPage.getAsJsonArray("items").size());
        String cursor = firstPage.get("nextAfterId").getAsString();
        var secondPage = json(get(messages + "?afterId=" + cursor + "&limit=2", omarToken));
        assertEquals(1, secondPage.getAsJsonArray("items").size());
        assertTrue(Long.parseLong(secondPage.getAsJsonArray("items").get(0).getAsJsonObject().get("id").getAsString()) > Long.parseLong(cursor));
        assertEquals(0, json(get(messages + "?afterId=" + items.get(2).getAsJsonObject().get("id").getAsString(), saraToken))
                .getAsJsonArray("items").size(), "polling with the last ID returns nothing new");
        for (String badQuery : new String[]{"?limit=0", "?limit=101", "?afterId=abc", "?since=1", "?limit=1&limit=2"}) {
            assertEquals(400, get(messages + badQuery, saraToken).statusCode(), badQuery);
        }

        assertEquals(200, get(messages + "/" + messageId, omarToken).statusCode());
        assertEquals(404, get(messages + "/999999999999", omarToken).statusCode());

        // Non-members can't learn the conversation exists: 404 everywhere, never 403.
        assertEquals(404, get("/api/conversations/" + id, lailaToken).statusCode());
        assertEquals(404, get(messages, karimToken).statusCode());
        assertEquals(404, get(messages + "/" + messageId, karimToken).statusCode());
        assertEquals(404, post(messages, karimToken, "{\"clientMessageId\":\"k\",\"body\":\"hi\"}").statusCode());
        assertEquals(404, get("/api/conversations/999999999999", saraToken).statusCode());
    }

    @Test void listingShowsOnlyCurrentFriendsAndRemovalKeepsHistory() throws Exception {
        String omarChat = json(post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + omar + "\"}")).get("id").getAsString();
        String karimChat = json(post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + karim + "\"}")).get("id").getAsString();
        assertEquals(201, post("/api/conversations/" + omarChat + "/messages", saraToken, "{\"clientMessageId\":\"a\",\"body\":\"hello\"}").statusCode());

        var list = json(get("/api/conversations", saraToken));
        assertEquals(List.of(omarChat, karimChat), ids(list));
        var first = json(get("/api/conversations?limit=1", saraToken));
        assertEquals(List.of(omarChat), ids(first));
        assertEquals(omarChat, first.get("nextAfterId").getAsString());
        assertEquals(List.of(karimChat), ids(json(get("/api/conversations?afterId=" + omarChat, saraToken))));
        assertEquals(List.of(omarChat), ids(json(get("/api/conversations", omarToken))));
        assertEquals(0, ids(json(get("/api/conversations", lailaToken))).size());
        var single = json(get("/api/conversations/" + omarChat, omarToken));
        assertEquals(Long.toString(sara), single.getAsJsonObject("friend").get("id").getAsString());

        setFriendship(sara, omar, "REMOVED");
        assertEquals(List.of(karimChat), ids(json(get("/api/conversations", saraToken))));
        assertEquals(403, get("/api/conversations/" + omarChat, saraToken).statusCode());
        assertEquals(403, get("/api/conversations/" + omarChat + "/messages", omarToken).statusCode());
        assertEquals(403, post("/api/conversations/" + omarChat + "/messages", saraToken, "{\"clientMessageId\":\"b\",\"body\":\"still there?\"}").statusCode());
        assertEquals(403, post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + omar + "\"}").statusCode());
        assertEquals(1, countMessages(omarChat), "history is kept after removal");

        setFriendship(sara, omar, "ACCEPTED");
        var restored = json(get("/api/conversations/" + omarChat + "/messages", omarToken));
        assertEquals(1, restored.getAsJsonArray("items").size());
        assertEquals(200, post("/api/conversations/direct", omarToken, "{\"friendUserId\":\"" + sara + "\"}").statusCode());
    }

    private List<String> ids(JsonObject page) {
        List<String> result = new ArrayList<>();
        page.getAsJsonArray("items").forEach(item -> result.add(item.getAsJsonObject().get("id").getAsString()));
        return result;
    }

    private long user(Connection db, String username, String displayName) throws SQLException {
        try (var query = db.prepareStatement("INSERT INTO users(username,email,display_name,password_hash,birth_date) VALUES (?,?,?,?,'2000-02-29')",
                Statement.RETURN_GENERATED_KEYS)) {
            query.setString(1, username);
            query.setString(2, username + "@example.test");
            query.setString(3, displayName);
            query.setString(4, "NOT_A_USABLE_LOGIN_HASH");
            query.executeUpdate();
            try (var keys = query.getGeneratedKeys()) {
                keys.next();
                long id = keys.getLong(1);
                users.add(id);
                return id;
            }
        }
    }

    private static void friendship(Connection db, long a, long b, String status) throws SQLException {
        try (var query = db.prepareStatement("INSERT INTO friendships(user_low_id,user_high_id,requested_by,status) VALUES (?,?,?,?)")) {
            query.setLong(1, Math.min(a, b));
            query.setLong(2, Math.max(a, b));
            query.setLong(3, a);
            query.setString(4, status);
            query.executeUpdate();
        }
    }

    private static void setFriendship(long a, long b, String status) throws SQLException {
        try (var db = Database.openConnection(); var query = db.prepareStatement(
                "UPDATE friendships SET status=? WHERE user_low_id=? AND user_high_id=?")) {
            query.setString(1, status);
            query.setLong(2, Math.min(a, b));
            query.setLong(3, Math.max(a, b));
            assertEquals(1, query.executeUpdate());
        }
    }

    private static int countMessages(String conversationId) throws SQLException {
        try (var db = Database.openConnection(); var query = db.prepareStatement("SELECT COUNT(*) FROM messages WHERE conversation_id=?")) {
            query.setLong(1, Long.parseLong(conversationId));
            try (var rows = query.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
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
