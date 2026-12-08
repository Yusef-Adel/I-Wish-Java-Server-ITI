package iti.iwish.server.common.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Register before server.start(); templates use whole segments such as /api/users/{id}. */
public final class Router implements HttpHandler {
    @FunctionalInterface
    public interface Handler { void handle(HttpExchange exchange) throws Exception; }
    private record Route(String method, String path, Handler handler) {}
    private final List<Route> routes = new ArrayList<>();

    public Router add(String method, String path, Handler handler) {
        if (routes.stream().anyMatch(r -> r.method.equals(method) && r.path.equals(path))) {
            throw new IllegalArgumentException("Duplicate route: " + method + " " + path);
        }
        routes.add(new Route(method, path, handler));
        return this;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            var allowed = new LinkedHashSet<String>();
            for (Route route : routes) {
                if (!matches(route.path, exchange.getRequestURI().getRawPath())) continue;
                allowed.add(route.method);
                if (route.method.equals(exchange.getRequestMethod())) {
                    route.handler.handle(exchange);
                    return;
                }
            }
            if (allowed.isEmpty()) {
                HttpResponses.error(exchange, 404, "NOT_FOUND", "Not found.");
            } else {
                exchange.getResponseHeaders().set("Allow", String.join(", ", allowed));
                HttpResponses.error(exchange, 405, "METHOD_NOT_ALLOWED", "Method not allowed.");
            }
        } catch (ApiException error) {
            if (error.status() == 401) exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
            HttpResponses.error(exchange, error.status(), error.code(), error.getMessage());
        } catch (SQLException error) {
            HttpResponses.error(exchange, 503, "DATABASE_UNAVAILABLE", "Database is unavailable or not initialized.");
        } catch (Exception error) {
            // Never return SQL, credentials, request bodies or stack traces to clients.
            System.err.println("HTTP handler failed: " + error.getClass().getSimpleName());
            HttpResponses.error(exchange, 500, "INTERNAL_ERROR", "The request could not be completed.");
        }
    }

    private boolean matches(String template, String path) {
        String[] expected = template.split("/", -1);
        String[] actual = path.split("/", -1);
        if (expected.length != actual.length) return false;
        for (int i = 0; i < expected.length; i++) {
            if (expected[i].startsWith("{") && expected[i].endsWith("}")) {
                if (!actual[i].matches("[1-9][0-9]{0,18}")) return false;
            } else if (!expected[i].equals(actual[i])) return false;
        }
        return true;
    }

    /** IDs are positive signed BIGINTs. Call only after the matching template was routed. */
    public static long id(HttpExchange exchange, int segment) {
        try {
            long id = Long.parseLong(exchange.getRequestURI().getRawPath().split("/")[segment]);
            if (id <= 0) throw new NumberFormatException();
            return id;
        } catch (NumberFormatException | IndexOutOfBoundsException error) {
            throw new ApiException(400, "INVALID_ID", "Invalid resource ID.");
        }
    }
}
