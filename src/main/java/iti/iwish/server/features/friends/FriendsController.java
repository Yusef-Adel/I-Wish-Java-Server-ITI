package iti.iwish.server.features.friends;

import com.google.gson.JsonObject;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.http.ApiException;
import iti.iwish.server.common.http.HttpRequests;
import iti.iwish.server.common.http.HttpResponses;
import iti.iwish.server.common.http.Router;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class FriendsController {
    private final FriendsService service;

    public FriendsController() {
        this(new FriendsService());
    }

    public FriendsController(FriendsService service) {
        this.service = service;
    }

    public void registerRoutes(Router router) {
        router.add("POST", "/api/friend-requests", e -> {
            long user = SessionService.requireUser(e);
            HttpRequests.noQuery(e);
            JsonObject body = requestBody(e);
            long recipientId = positiveId(string(body, "recipientId"));
            FriendsService.SendResult result = service.sendFriendRequest(user, recipientId);

            if (result.created()) {
                e.getResponseHeaders().set("Location", "/api/friend-requests/" + result.friendship().id());
            }

            HttpResponses.send(e, result.created() ? 201 : 200, result.friendship());
        }).add("GET", "/api/friend-requests", e -> {
            long user = SessionService.requireUser(e);
            Map<String, String> query = query(e);
            String direction = query.getOrDefault("direction", "incoming");

            if (!direction.equals("incoming") && !direction.equals("outgoing")) {
                throw invalidQuery("Direction must be incoming or outgoing.");
            }

            long afterId = number(query, "afterId", 0, Long.MAX_VALUE);
            int limit = (int) number(query, "limit", 50, 100);
            HttpResponses.send(e, 200, service.listRequests(user, direction, afterId, limit));
        }).add("GET", "/api/friend-requests/{id}", e -> {
            long user = SessionService.requireUser(e);
            HttpRequests.noQuery(e);
            long requestId = Router.id(e, 3);
            HttpResponses.send(e, 200, service.getRequest(user, requestId));
        }).add("PUT", "/api/friend-requests/{id}", e -> {
            long user = SessionService.requireUser(e);
            HttpRequests.noQuery(e);
            long requestId = Router.id(e, 3);
            JsonObject body = decisionBody(e);
            String decision = string(body, "decision");

            if (!decision.equals("ACCEPT") && !decision.equals("DECLINE")) {
                throw new ApiException(400, "VALIDATION_ERROR", "Decision must be ACCEPT or DECLINE.");
            }

            HttpResponses.send(e, 200, service.decideRequest(user, requestId, decision));
        }).add("DELETE", "/api/friend-requests/{id}", e -> {
            long user = SessionService.requireUser(e);
            HttpRequests.noQuery(e);
            long requestId = Router.id(e, 3);
            service.cancelRequest(user, requestId);
            HttpResponses.send(e, 204, null);
        }).add("GET", "/api/friends", e -> {
            long user = SessionService.requireUser(e);
            Map<String, String> query = query(e);
            long afterId = number(query, "afterId", 0, Long.MAX_VALUE);
            int limit = (int) number(query, "limit", 50, 100);
            HttpResponses.send(e, 200, service.listFriends(user, afterId, limit));
        }).add("DELETE", "/api/friends/{friendUserId}", e -> {
            long user = SessionService.requireUser(e);
            HttpRequests.noQuery(e);
            long friendUserId = Router.id(e, 3);
            service.removeFriend(user, friendUserId);
            HttpResponses.send(e, 204, null);
        });
    }

    private static JsonObject requestBody(com.sun.net.httpserver.HttpExchange exchange) throws java.io.IOException {
        JsonObject body = HttpRequests.jsonObject(exchange);

        if (!body.keySet().equals(Set.of("recipientId"))) {
            throw new ApiException(400, "VALIDATION_ERROR", "Provide exactly the recipientId field.");
        }

        return body;
    }

    private static JsonObject decisionBody(com.sun.net.httpserver.HttpExchange exchange) throws java.io.IOException {
        JsonObject body = HttpRequests.jsonObject(exchange);

        if (!body.keySet().equals(Set.of("decision"))) {
            throw new ApiException(400, "VALIDATION_ERROR", "Provide exactly the decision field.");
        }

        return body;
    }

    private static String string(JsonObject body, String name) {
        var value = body.get(name);

        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new ApiException(400, "VALIDATION_ERROR", name + " must be a string.");
        }

        return value.getAsString();
    }

    private static long positiveId(String value) {
        try {
            if (!value.matches("[1-9][0-9]{0,18}")) {
                throw new NumberFormatException();
            }

            return Long.parseLong(value);
        } catch (NumberFormatException error) {
            throw new ApiException(400, "INVALID_ID", "Invalid recipient ID.");
        }
    }

    private static Map<String, String> query(com.sun.net.httpserver.HttpExchange exchange) {
        Map<String, String> result = new HashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();

        if (raw == null) return result;

        try {
            for (String pair : raw.split("&", -1)) {
                String[] pieces = pair.split("=", -1);

                if (pieces.length != 2) {
                    throw invalidQuery("Invalid query parameters.");
                }

                String key = URLDecoder.decode(pieces[0], StandardCharsets.UTF_8);
                String value = URLDecoder.decode(pieces[1], StandardCharsets.UTF_8);

                if ((!key.equals("afterId") && !key.equals("limit") && !key.equals("direction"))
                        || result.putIfAbsent(key, value) != null) {
                    throw invalidQuery("Unknown or duplicate query parameter.");
                }
            }

            return result;
        } catch (IllegalArgumentException error) {
            throw invalidQuery("Invalid query parameters.");
        }
    }

    private static long number(Map<String, String> query, String key, long fallback, long max) {
        if (!query.containsKey(key)) return fallback;

        try {
            String value = query.get(key);

            if (key.equals("afterId")) {
                if (!value.matches("0|[1-9][0-9]{0,18}")) {
                    throw new NumberFormatException();
                }
            } else if (!value.matches("[1-9][0-9]{0,18}")) {
                throw new NumberFormatException();
            }

            long parsed = Long.parseLong(value);

            if (parsed > max) throw new NumberFormatException();

            return parsed;
        } catch (NumberFormatException error) {
            throw invalidQuery("Invalid " + key + ".");
        }
    }

    private static ApiException invalidQuery(String message) {
        return new ApiException(400, "INVALID_QUERY", message);
    }
}
