package iti.iwish.server.features.chat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.Router;
import iti.iwish.server.features.chat.data.MessageRepository;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Worst cases for chat over real HTTP + MySQL: simultaneous sends, retries, an unfriend in the middle of
 * sending, hostile text, broken requests and long histories. Same setup and clean-up rules as
 * ChatIntegrationTest: fictional users only, and it deletes exactly its own rows.
 */
@EnabledIfEnvironmentVariable(named = "IWISH_DB_INTEGRATION", matches = "true")
class ChatWorstCaseIntegrationTest {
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

    /**
     * The client polls with "messages after the last ID I have". If message 11 became visible before
     * message 10, a poll in between would move past 10 and never show it.
     */
    @Test void aPollerNeverMissesAMessageWhileBothFriendsSendAtTheSameTime() throws Exception {
        String chat = openChat();
        AtomicBoolean sending = new AtomicBoolean(true);
        List<String> polled = new ArrayList<>();
        CompletableFuture<Void> poller = CompletableFuture.runAsync(() -> {
            String cursor = null;
            boolean last = false;
            while (!last) {
                last = !sending.get(); // one more full read after the last send
                String next = cursor;
                do {
                    cursor = next;
                    for (String id : ids(json(getUnchecked(messages(chat) + "?limit=100"
                            + (cursor == null ? "" : "&afterId=" + cursor), saraToken)))) {
                        polled.add(id);
                        next = id;
                    }
                } while (next != null && !next.equals(cursor));
            }
        }, executor);
        Set<String> saved = new HashSet<>();
        List<CompletableFuture<List<String>>> writers = new ArrayList<>();
        for (int writer = 0; writer < 8; writer++) {
            String token = writer % 2 == 0 ? saraToken : omarToken;
            String name = "w" + writer;
            writers.add(CompletableFuture.supplyAsync(() -> {
                List<String> sent = new ArrayList<>();
                for (int i = 0; i < 40; i++) {
                    var response = sendUnchecked(chat, token, name + "-" + i, "message " + i);
                    assertEquals(201, response.statusCode(), response.body());
                    sent.add(json(response).get("id").getAsString());
                }
                return sent;
            }, executor));
        }
        for (var writer : writers) saved.addAll(writer.get(60, TimeUnit.SECONDS));
        sending.set(false);
        poller.get(30, TimeUnit.SECONDS);

        assertEquals(320, saved.size());
        Set<String> missed = new HashSet<>(saved);
        polled.forEach(missed::remove);
        assertEquals(Set.of(), missed, "messages the poller never saw");
        assertEquals(320, polled.size(), "each message once");
        List<Long> order = polled.stream().map(Long::parseLong).toList();
        assertEquals(order.stream().sorted().toList(), order);
    }

    /** The same race, forced: one message is saved but not committed yet while the friend sends and I poll. */
    @Test void aSlowSaveIsNotSkippedByAPollThatRunsMeanwhile() throws Exception {
        String chat = openChat();
        CountDownLatch inserted = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        CompletableFuture<Long> slow = CompletableFuture.supplyAsync(() -> {
            try {
                return Database.transaction(db -> {
                    long id = new MessageRepository().insert(db, Long.parseLong(chat), omar, "slow", "saved slowly");
                    inserted.countDown();
                    try { assertTrue(commit.await(10, TimeUnit.SECONDS)); }
                    catch (InterruptedException error) { throw new IllegalStateException(error); }
                    return id;
                });
            } catch (SQLException error) { throw new IllegalStateException(error); }
        }, executor);
        assertTrue(inserted.await(10, TimeUnit.SECONDS));
        var quick = sendAsync(chat, saraToken, "quick", "saved quickly");
        Thread.sleep(500);
        List<String> polled = new ArrayList<>(ids(json(get(messages(chat), saraToken))));
        commit.countDown();
        String slowId = Long.toString(slow.get(10, TimeUnit.SECONDS));
        String quickId = json(quick.get(10, TimeUnit.SECONDS)).get("id").getAsString();

        polled.addAll(ids(json(get(messages(chat) + (polled.isEmpty() ? "" : "?afterId=" + polled.getLast()), saraToken))));
        assertEquals(List.of(slowId, quickId), polled);
    }

    @Test void theSameMessageRetriedManyTimesAtOnceIsSavedOnce() throws Exception {
        String chat = openChat();
        List<CompletableFuture<HttpResponse<String>>> retries = new ArrayList<>();
        for (int i = 0; i < 12; i++) retries.add(sendAsync(chat, saraToken, "retry-1", "only once"));
        CompletableFuture.allOf(retries.toArray(CompletableFuture[]::new)).get(30, TimeUnit.SECONDS);
        List<Integer> statuses = retries.stream().map(r -> r.join().statusCode()).sorted().toList();
        assertEquals(11, statuses.stream().filter(status -> status == 200).count(), statuses.toString());
        assertEquals(1, statuses.stream().filter(status -> status == 201).count(), statuses.toString());
        assertEquals(1, retries.stream().map(r -> json(r.join()).get("id").getAsString()).distinct().count());
        assertEquals(1, countMessages(chat));
    }

    @Test void anUnfriendInTheMiddleOfSendingKeepsExactlyTheAcceptedMessages() throws Exception {
        String chat = openChat();
        List<CompletableFuture<HttpResponse<String>>> sends = new ArrayList<>();
        for (int i = 0; i < 20; i++) sends.add(sendAsync(chat, i % 2 == 0 ? saraToken : omarToken, "u-" + i, "hi " + i));
        setFriendship(sara, omar, "REMOVED");
        assertEquals(403, send(chat, saraToken, "after", "too late").statusCode());
        for (int i = 20; i < 30; i++) sends.add(sendAsync(chat, saraToken, "u-" + i, "hi " + i));
        CompletableFuture.allOf(sends.toArray(CompletableFuture[]::new)).get(30, TimeUnit.SECONDS);
        List<Integer> statuses = sends.stream().map(r -> r.join().statusCode()).toList();
        assertTrue(statuses.stream().allMatch(status -> status == 201 || status == 403), statuses.toString());
        assertTrue(statuses.subList(20, 30).stream().allMatch(status -> status == 403), statuses.toString());
        assertEquals(statuses.stream().filter(status -> status == 201).count(), countMessages(chat));
    }

    @Test void readMarksArrivingTogetherAndOutOfOrderEndAtTheNewest() throws Exception {
        String chat = openChat();
        List<String> sent = new ArrayList<>();
        for (int i = 0; i < 10; i++) sent.add(json(send(chat, saraToken, "r-" + i, "read me " + i)).get("id").getAsString());
        List<CompletableFuture<HttpResponse<String>>> marks = new ArrayList<>();
        for (int i = 9; i >= 0; i--) {
            marks.add(client.sendAsync(request("POST", "/api/conversations/" + chat + "/read", omarToken,
                    "{\"lastReadMessageId\":\"" + sent.get(i) + "\"}"), HttpResponse.BodyHandlers.ofString()));
        }
        for (var mark : marks) assertEquals(204, mark.get(30, TimeUnit.SECONDS).statusCode());
        JsonObject seen = json(get(messages(chat) + "/" + sent.getLast() + "/seen", saraToken));
        assertEquals(1, seen.getAsJsonArray("seenBy").size(), seen.toString());
    }

    @Test void aMessageFromAnotherChatCannotBeReadOrMarkedThroughThisOne() throws Exception {
        String omarChat = openChat();
        String karimChat = json(post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + karim + "\"}")).get("id").getAsString();
        String secret = json(send(omarChat, saraToken, "x", "only for Omar")).get("id").getAsString();
        assertEquals(404, get(messages(karimChat) + "/" + secret, karimToken).statusCode());
        assertEquals(404, get(messages(karimChat) + "/" + secret + "/seen", saraToken).statusCode());
        assertEquals(404, post("/api/conversations/" + karimChat + "/read", karimToken,
                "{\"lastReadMessageId\":\"" + secret + "\"}").statusCode());
    }

    @Test void unusualTextComesBackExactlyAsItWasSent() throws Exception {
        String chat = openChat();
        List<String> texts = List.of("'); DROP TABLE messages; -- \\ \" % _", "<script>alert(1)</script> &amp; {{x}}",
                "أهلًا يا عمر، نجيب الهدية دي؟ 🎁", "👨‍👩‍👧‍👦🏳️‍🌈👍🏽", "line one\nline two\r\n\tindented", "null", "0",
                "👨‍👩‍👧‍👦".repeat(285), "é e\u0301", "\u202Eright to left");
        for (int i = 0; i < texts.size(); i++) {
            var sent = send(chat, saraToken, "t-" + i, texts.get(i));
            assertEquals(201, sent.statusCode(), texts.get(i));
            assertEquals(texts.get(i), json(sent).get("body").getAsString());
            assertEquals(200, send(chat, saraToken, "t-" + i, texts.get(i)).statusCode(), "retry of " + texts.get(i));
        }
        List<String> saved = new ArrayList<>();
        json(get(messages(chat), omarToken)).getAsJsonArray("items")
                .forEach(item -> saved.add(item.getAsJsonObject().get("body").getAsString()));
        assertEquals(texts, saved);
    }

    @Test void aMessageWithNothingVisibleIsRefused() throws Exception {
        String chat = openChat();
        for (String blank : List.of("", " \n\t ", "\u00A0", "\u200B", "\u200B \u200D\uFEFF", "\u202E", "\u2028")) {
            assertEquals(400, send(chat, saraToken, "blank", blank).statusCode(),
                    blank.codePoints().mapToObj(Integer::toHexString).toList().toString());
        }
        assertEquals(0, countMessages(chat));
    }

    @Test void brokenRequestsAlwaysGetACleanAnswer() throws Exception {
        String chat = openChat();
        List<String> bodies = List.of("", "null", "[]", "\"text\"", "{", "{\"clientMessageId\":\"a\"",
                "{\"clientMessageId\":\"a\",\"body\":null}", "{\"clientMessageId\":null,\"body\":\"x\"}",
                "{\"clientMessageId\":\"a\",\"body\":{\"x\":1}}", "{\"clientMessageId\":\"" + "a".repeat(65) + "\",\"body\":\"x\"}",
                "{\"clientMessageId\":\"a\",\"body\":\"\\u0000\"}",
                "{\"clientMessageId\":\"a\",\"body\":" + "[".repeat(30_000) + "]".repeat(30_000) + "}");
        for (String body : bodies) {
            var response = post(messages(chat), saraToken, body);
            assertEquals(400, response.statusCode(), body.substring(0, Math.min(80, body.length())));
            assertTrue(json(response).has("error"));
        }
        assertEquals(413, post(messages(chat), saraToken, "{\"clientMessageId\":\"a\",\"body\":\"" + "x".repeat(70_000) + "\"}").statusCode());
        assertEquals(400, get("/api/conversations/9999999999999999999/messages", saraToken).statusCode(), "ID above BIGINT");
        assertEquals(404, get("/api/conversations/-1/messages", saraToken).statusCode());
        assertEquals(200, get(messages(chat) + "?afterId=" + Long.MAX_VALUE, saraToken).statusCode());
        assertEquals(0, countMessages(chat));
    }

    @Test void anExpiredOrUnknownSessionIsRefusedOnEveryRoute() throws Exception {
        String chat = openChat();
        String message = json(send(chat, saraToken, "s", "hello")).get("id").getAsString();
        try (var db = Database.openConnection(); var update = db.prepareStatement(
                "UPDATE sessions SET created_at = NOW(6) - INTERVAL 2 DAY, expires_at = NOW(6) - INTERVAL 1 SECOND WHERE user_id=?")) {
            update.setLong(1, sara);
            assertEquals(1, update.executeUpdate());
        }
        for (String token : List.of(saraToken, "x".repeat(43))) {
            assertEquals(401, get("/api/conversations", token).statusCode());
            assertEquals(401, get("/api/conversations/" + chat, token).statusCode());
            assertEquals(401, get(messages(chat), token).statusCode());
            assertEquals(401, get(messages(chat) + "/" + message, token).statusCode());
            assertEquals(401, get(messages(chat) + "/" + message + "/seen", token).statusCode());
            assertEquals(401, send(chat, token, "s2", "still me?").statusCode());
            assertEquals(401, post("/api/conversations/" + chat + "/read", token, "{\"lastReadMessageId\":\"" + message + "\"}").statusCode());
            assertEquals(401, post("/api/conversations/direct", token, "{\"friendUserId\":\"" + omar + "\"}").statusCode());
        }
        assertEquals(1, countMessages(chat));
    }

    @Test void aLongHistoryPagesThroughWithoutGapsOrRepeats() throws Exception {
        String chat = openChat();
        Database.transaction(db -> {
            try (var insert = db.prepareStatement(
                    "INSERT INTO messages(conversation_id, sender_id, client_message_id, body) VALUES (?, ?, ?, ?)")) {
                for (int i = 0; i < 1050; i++) {
                    insert.setLong(1, Long.parseLong(chat));
                    insert.setLong(2, i % 2 == 0 ? sara : omar);
                    insert.setString(3, "h-" + i);
                    insert.setString(4, "history " + i);
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            return null;
        });
        List<String> read = new ArrayList<>();
        String cursor = "";
        while (cursor != null) {
            JsonObject page = json(get(messages(chat) + cursor, omarToken));
            page.getAsJsonArray("items").forEach(item -> read.add(item.getAsJsonObject().get("body").getAsString()));
            cursor = page.get("nextAfterId").isJsonNull() ? null : "?afterId=" + page.get("nextAfterId").getAsString();
        }
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 1050; i++) expected.add("history " + i);
        assertEquals(expected, read);
    }

    private String openChat() throws Exception {
        return json(post("/api/conversations/direct", saraToken, "{\"friendUserId\":\"" + omar + "\"}")).get("id").getAsString();
    }

    private static String messages(String chat) {
        return "/api/conversations/" + chat + "/messages";
    }

    private static String messageJson(String clientMessageId, String text) {
        JsonObject body = new JsonObject();
        body.addProperty("clientMessageId", clientMessageId);
        body.addProperty("body", text);
        return body.toString();
    }

    private HttpResponse<String> send(String chat, String token, String clientMessageId, String text) throws Exception {
        return post(messages(chat), token, messageJson(clientMessageId, text));
    }

    private CompletableFuture<HttpResponse<String>> sendAsync(String chat, String token, String clientMessageId, String text) {
        return client.sendAsync(request("POST", messages(chat), token, messageJson(clientMessageId, text)),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> sendUnchecked(String chat, String token, String clientMessageId, String text) {
        return sendAsync(chat, token, clientMessageId, text).join();
    }

    private HttpResponse<String> getUnchecked(String path, String token) {
        return client.sendAsync(request("GET", path, token, null), HttpResponse.BodyHandlers.ofString()).join();
    }

    private List<String> ids(JsonObject page) {
        List<String> result = new ArrayList<>();
        page.getAsJsonArray("items").forEach(item -> result.add(item.getAsJsonObject().get("id").getAsString()));
        return result;
    }

    private long user(Connection db, String username, String displayName) throws SQLException {
        try (var query = db.prepareStatement("INSERT INTO users(username,email,display_name,password_hash) VALUES (?,?,?,?)",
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
