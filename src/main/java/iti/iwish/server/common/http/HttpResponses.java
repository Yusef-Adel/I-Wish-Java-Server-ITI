package iti.iwish.server.common.http;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class HttpResponses {
    public static final Gson JSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    private HttpResponses() {}

    public static void error(HttpExchange exchange, int status, String code, String message) throws IOException {
        send(exchange, status, Map.of("error", Map.of("code", code, "message", message)));
    }

    public static void send(HttpExchange exchange, int status, Object body) throws IOException {
        sendJson(exchange, status, JSON.toJson(body));
    }

    public static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        try (exchange) {
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            boolean noBody = exchange.getRequestMethod().equals("HEAD") || status == 204;
            exchange.sendResponseHeaders(status, noBody ? -1 : bytes.length);
            if (!noBody) {
                // Finish/flush the response before exchange.close drains an unread rejected upload.
                // Java 21 can otherwise close the socket with the JSON body still buffered.
                try (var response = exchange.getResponseBody()) { response.write(bytes); }
            }
        }
    }
}
