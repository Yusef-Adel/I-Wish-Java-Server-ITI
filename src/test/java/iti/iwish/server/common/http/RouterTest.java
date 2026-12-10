package iti.iwish.server.common.http;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.sql.SQLException;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class RouterTest {
    private HttpServer server;
    private HttpClient client;
    private URI base;

    @BeforeEach void start() throws Exception {
        Router router = new Router()
                .add("PUT", "/api/reject-upload", e -> { e.getRequestBody().readNBytes(20 * 1024 * 1024 + 1); throw new ApiException(413, "PAYLOAD_TOO_LARGE", "Video exceeds 20 MiB."); })
                .add("GET", "/api/null", e -> HttpResponses.send(e, 200, java.util.Collections.singletonMap("nextAfterId", null)))
                .add("DELETE", "/api/empty", e -> HttpResponses.send(e, 204, null))
                .add("POST", "/api/echo", e -> HttpResponses.send(e, 200, HttpRequests.jsonObject(e)))
                .add("GET", "/api/users/{id}", e -> HttpResponses.send(e, 200, Router.id(e, 3)))
                .add("GET", "/api/sql-error", e -> { throw new SQLException("secret password SQL"); })
                .add("GET", "/api/error", e -> { throw new IllegalStateException("private details"); });
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", router);
        server.start();
        base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = HttpClient.newHttpClient();
    }
    @AfterEach void stop() { client.shutdownNow(); server.stop(0); }

    @Test void validatesJsonAndBodyLimits() throws Exception {
        assertEquals("مرحبا", JsonParser.parseString(post("application/json", "{\"text\":\"مرحبا\"}").body())
                .getAsJsonObject().get("text").getAsString());
        for (String body : new String[]{"", "null", "[]", "{x:1}", "{} {}", "{\"x\":NaN}"}) {
            assertEquals(400, post("application/json", body).statusCode(), body);
        }
        assertEquals(415, post("text/plain", "{}").statusCode());
        assertEquals(413, post("application/json", "x".repeat(65537)).statusCode());
        var invalidUtf8 = HttpRequest.newBuilder(base.resolve("/api/echo"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(new byte[]{(byte) 0xff})).build();
        assertEquals(400, client.send(invalidUtf8, HttpResponse.BodyHandlers.ofString()).statusCode());
    }
    @Test void routesIdsAndHidesInternalDetails() throws Exception {
        assertEquals("{\"nextAfterId\":null}", get("/api/null").body());
        var empty = client.send(HttpRequest.newBuilder(base.resolve("/api/empty")).DELETE().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(204, empty.statusCode());
        assertEquals("", empty.body());
        assertEquals("42", get("/api/users/42").body());
        assertEquals(404, get("/api/users/42/extra").statusCode());
        assertEquals(404, get("/api/users/0").statusCode());
        assertEquals(400, get("/api/users/9999999999999999999").statusCode());
        var sql = get("/api/sql-error");
        assertEquals(503, sql.statusCode());
        assertFalse(sql.body().contains("secret"));
        assertEquals("DATABASE_UNAVAILABLE", JsonParser.parseString(sql.body()).getAsJsonObject()
                .getAsJsonObject("error").get("code").getAsString());
        var error = get("/api/error");
        assertEquals(500, error.statusCode());
        assertFalse(error.body().contains("private"));
    }
    @Test void deliversCompleteJsonWhenRejectingAtTheStreamingLimit() throws Exception {
        byte[] oversized = new byte[20 * 1024 * 1024 + 1];
        var request = HttpRequest.newBuilder(base.resolve("/api/reject-upload"))
                .timeout(java.time.Duration.ofSeconds(15))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(oversized)).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(413, response.statusCode());
        assertEquals("PAYLOAD_TOO_LARGE", JsonParser.parseString(response.body()).getAsJsonObject()
                .getAsJsonObject("error").get("code").getAsString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(base.resolve(path)).build(), HttpResponse.BodyHandlers.ofString());
    }
    private HttpResponse<String> post(String type, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(base.resolve("/api/echo")).header("Content-Type", type)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
