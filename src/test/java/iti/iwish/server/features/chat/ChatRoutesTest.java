package iti.iwish.server.features.chat;

import com.sun.net.httpserver.HttpServer;
import iti.iwish.server.common.http.ApiException;
import iti.iwish.server.common.http.Router;
import iti.iwish.server.features.chat.ui.ChatController;
import iti.iwish.server.features.chat.logic.MessageBody;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Route shapes, authentication-first behavior and body rules that need no database. */
class ChatRoutesTest {
    private HttpServer server;
    private HttpClient client;
    private URI origin;

    @BeforeEach void start() throws Exception {
        Router router = new Router();
        new ChatController().registerRoutes(router);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", router);
        server.start();
        origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = HttpClient.newHttpClient();
    }

    @AfterEach void stop() {
        client.shutdownNow();
        server.stop(0);
    }

    @Test void everyRouteRequiresASessionBeforeTouchingInput() throws Exception {
        String[][] routes = {
                {"POST", "/api/conversations/direct", "{\"friendUserId\":\"2\"}"},
                {"GET", "/api/conversations", null},
                {"GET", "/api/conversations/15", null},
                {"GET", "/api/conversations/15/messages?afterId=1", null},
                {"POST", "/api/conversations/15/messages", "{\"clientMessageId\":\"a\",\"body\":\"hi\"}"},
                {"GET", "/api/conversations/15/messages/19", null},
        };
        for (String[] route : routes) {
            var response = send(route[0], route[1], route[2], null);
            assertEquals(401, response.statusCode(), route[1]);
            assertEquals("Bearer", response.headers().firstValue("WWW-Authenticate").orElseThrow());
            assertTrue(response.body().contains("UNAUTHENTICATED"));
        }
        // A caller-supplied identity header is not authentication.
        var forged = HttpRequest.newBuilder(origin.resolve("/api/conversations")).header("X-User-Id", "1").build();
        assertEquals(401, client.send(forged, HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(401, send("GET", "/api/conversations", null, "Bearer short").statusCode());
    }

    @Test void routeShapesFollowTheSharedRouter() throws Exception {
        var wrongMethod = send("GET", "/api/conversations/direct", null, null);
        assertEquals(405, wrongMethod.statusCode());
        assertEquals("POST", wrongMethod.headers().firstValue("Allow").orElseThrow());
        assertEquals(404, send("GET", "/api/conversations/abc", null, null).statusCode());
        assertEquals(404, send("GET", "/api/conversations/0/messages", null, null).statusCode());
        assertEquals(404, send("GET", "/api/conversations/15/messages/19/extra", null, null).statusCode());
        assertEquals(405, send("DELETE", "/api/conversations/15/messages/19", null, null).statusCode());
    }

    @Test void messageBodiesAreTrimmedAndBounded() {
        assertEquals("Shall we\nget this one?", MessageBody.clean("  Shall we\nget this one?\n "));
        assertEquals(2000, MessageBody.clean("🎁".repeat(2000)).codePointCount(0, 4000));
        for (String invalid : new String[]{"", "   \n\t ", "x".repeat(2001), "bell\u0007"}) {
            var error = assertThrows(ApiException.class, () -> MessageBody.clean(invalid), invalid);
            assertEquals(400, error.status());
            assertEquals("VALIDATION_ERROR", error.code());
        }
    }

    private HttpResponse<String> send(String method, String path, String body, String authorization) throws Exception {
        var request = HttpRequest.newBuilder(origin.resolve(path));
        if (authorization != null) request.header("Authorization", authorization);
        if (body != null) request.header("Content-Type", "application/json");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
