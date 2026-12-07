package iti.iwish.server;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ServerApplicationTest {
    private HttpServer server;
    private HttpClient client;
    private URI base;

    @BeforeEach
    void start() throws Exception {
        server = ServerApplication.createServer(new InetSocketAddress("127.0.0.1", 0));
        server.start();
        base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void stop() {
        client.shutdownNow();
        ServerApplication.stopServer(server);
    }

    @Test
    void healthAndRouteBoundaries() throws Exception {
        var health = request("GET", "/api/health");
        assertEquals(200, health.statusCode());
        assertEquals("{\"status\":\"ok\"}", health.body());
        assertTrue(health.headers().firstValue("Content-Type").orElseThrow().startsWith("application/json"));
        assertEquals(404, request("GET", "/api/health/extra").statusCode());
        assertEquals(404, request("GET", "/unknown").statusCode());
        var wrongMethod = request("POST", "/api/health");
        assertEquals(405, wrongMethod.statusCode());
        assertEquals("GET", wrongMethod.headers().firstValue("Allow").orElseThrow());
        assertEquals("", request("HEAD", "/api/health").body());
    }

    @Test
    void readinessIsSafeWhenDatabaseIsNotConfigured() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(System.getenv("IWISH_DB_USER") == null
                || System.getenv("IWISH_DB_PASSWORD") == null);
        var response = request("GET", "/api/ready");
        assertEquals(503, response.statusCode());
        assertTrue(response.body().contains("DATABASE_UNAVAILABLE"));
        assertFalse(response.body().contains("IWISH_DB_PASSWORD"));
        assertEquals(200, request("GET", "/api/health").statusCode());
    }

    @Test
    void handlesSeveralClients() {
        var requests = IntStream.range(0, 8).mapToObj(i -> client.sendAsync(
                HttpRequest.newBuilder(base.resolve("/api/health")).timeout(Duration.ofSeconds(5)).build(),
                HttpResponse.BodyHandlers.ofString())).toList();
        CompletableFuture.allOf(requests.toArray(CompletableFuture[]::new)).join();
        requests.forEach(result -> assertEquals(200, result.join().statusCode()));
    }

    private HttpResponse<String> request(String method, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(5))
                .method(method, HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
    }
}
