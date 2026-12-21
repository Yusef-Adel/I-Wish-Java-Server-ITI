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
        router.add("POST", "/api/friend-requests", exchange -> {
            long user = SessionService.requireUser(exchange);
            HttpRequests.noQuery(exchange);

            JsonObject body = body(
                    exchange,
                    Set.of("recipientId")
            );

            long recipientId = positiveId(
                    string(body, "recipientId")
            );

            FriendsService.SendResult result =
                    service.sendFriendRequest(user, recipientId);

            if (result.created()) {
                exchange.getResponseHeaders().set(
                        "Location",
                        "/api/friend-requests/" + result.friendship().id()
                );
            }

            HttpResponses.send(
                    exchange,
                    result.created() ? 201 : 200,
                    result.friendship()
            );
        }).add("GET", "/api/friend-requests", exchange -> {
            long user = SessionService.requireUser(exchange);
            Map<String, String> query = requestQuery(exchange);

            String direction = query.getOrDefault("direction", "incoming");
            long afterId = number(query, "afterId", 0, Long.MAX_VALUE);
            int limit = (int) number(query, "limit", 50, 100);

            HttpResponses.send(
                    exchange,
                    200,
                    service.listRequests(user, direction, afterId, limit)
            );
        }).add("GET", "/api/friend-requests/{id}", exchange -> {
            long user = SessionService.requireUser(exchange);
            HttpRequests.noQuery(exchange);

            long requestId = Router.id(exchange, 3);

            HttpResponses.send(
                    exchange,
                    200,
                    service.getRequest(user, requestId)
            );
        }).add("PUT", "/api/friend-requests/{id}", exchange -> {
            long user = SessionService.requireUser(exchange);
            HttpRequests.noQuery(exchange);

            long requestId = Router.id(exchange, 3);

            JsonObject body = body(
                    exchange,
                    Set.of("decision")
            );

            String decision = string(body, "decision");

            Friendship friendship = service.decideRequest(
                    user,
                    requestId,
                    decision
            );

            HttpResponses.send(exchange, 200, friendship);
        }).add("DELETE", "/api/friend-requests/{id}", exchange -> {
            long user = SessionService.requireUser(exchange);
            HttpRequests.noQuery(exchange);

            long requestId = Router.id(exchange, 3);

            service.cancelRequest(user, requestId);
            HttpResponses.send(exchange, 204, null);
        }).add("GET", "/api/friends/search", exchange -> {
            long user = SessionService.requireUser(exchange);
            Map<String, String> query = query(exchange);

            if (query.containsKey("afterId") || query.containsKey("limit")) {
                throw invalidQuery();
            }

            String search = query.getOrDefault("search", "");

            if (search.length() > 32) {
                throw invalidQuery();
            }

            HttpResponses.send(
                    exchange,
                    200,
                    service.searchUsers(user, search)
            );
        }).add("GET", "/api/friends", exchange -> {
            long user = SessionService.requireUser(exchange);
            Map<String, String> query = query(exchange);

            long afterId = number(
                    query,
                    "afterId",
                    0,
                    Long.MAX_VALUE
            );

            int limit = (int) number(
                    query,
                    "limit",
                    50,
                    100
            );

            String search = query.getOrDefault("search", "");

            if (search.length() > 32) {
                throw invalidQuery();
            }

            HttpResponses.send(
                    exchange,
                    200,
                    service.listFriends(user, afterId, limit, search)
            );
        }).add("DELETE", "/api/friends/{friendUserId}", exchange -> {
            long user = SessionService.requireUser(exchange);
            HttpRequests.noQuery(exchange);

            long friendUserId = Router.id(exchange, 3);
            service.removeFriend(user, friendUserId);

            HttpResponses.send(exchange, 204, null);
        });
    }

    private static JsonObject body(
            com.sun.net.httpserver.HttpExchange exchange,
            Set<String> expectedFields
    ) throws java.io.IOException {
        JsonObject body = HttpRequests.jsonObject(exchange);

        if (!body.keySet().equals(expectedFields)) {
            throw new ApiException(
                    400,
                    "VALIDATION_ERROR",
                    "The request body contains invalid fields."
            );
        }

        return body;
    }

    private static String string(JsonObject body, String name) {
        var value = body.get(name);

        if (value == null
                || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isString()) {
            throw new ApiException(
                    400,
                    "VALIDATION_ERROR",
                    name + " must be a string."
            );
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
            throw new ApiException(
                    400,
                    "INVALID_ID",
                    "Invalid recipient ID."
            );
        }
    }

    private static Map<String, String> query(
            com.sun.net.httpserver.HttpExchange exchange
    ) {
        Map<String, String> result = new HashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();

        if (raw == null) {
            return result;
        }

        try {
            for (String pair : raw.split("&", -1)) {
                String[] pieces = pair.split("=", -1);

                if (pieces.length != 2) {
                    throw invalidQuery();
                }

                String key = URLDecoder.decode(
                        pieces[0],
                        StandardCharsets.UTF_8
                );

                String value = URLDecoder.decode(
                        pieces[1],
                        StandardCharsets.UTF_8
                );

                if ((!key.equals("afterId") && !key.equals("limit")
                        && !key.equals("search"))
                        || result.putIfAbsent(key, value) != null) {
                    throw invalidQuery();
                }
            }

            return result;
        } catch (IllegalArgumentException error) {
            throw invalidQuery();
        }
    }

    private static Map<String, String> requestQuery(
            com.sun.net.httpserver.HttpExchange exchange
    ) {
        Map<String, String> parameters = new HashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();

        if (raw == null) {
            return parameters;
        }

        try {
            for (String pair : raw.split("&", -1)) {
                String[] pieces = pair.split("=", -1);

                if (pieces.length != 2) {
                    throw invalidQuery();
                }

                String key = URLDecoder.decode(
                        pieces[0],
                        StandardCharsets.UTF_8
                );

                String value = URLDecoder.decode(
                        pieces[1],
                        StandardCharsets.UTF_8
                );

                if ((!key.equals("direction")
                        && !key.equals("afterId")
                        && !key.equals("limit"))
                        || parameters.putIfAbsent(key, value) != null) {
                    throw invalidQuery();
                }
            }
        } catch (IllegalArgumentException error) {
            throw invalidQuery();
        }

        String direction = parameters.getOrDefault("direction", "incoming");

        if (!"incoming".equals(direction)
                && !"outgoing".equals(direction)) {
            throw invalidQuery();
        }

        return parameters;
    }

    private static long number(
            Map<String, String> query,
            String key,
            long fallback,
            long max
    ) {
        if (!query.containsKey(key)) {
            return fallback;
        }

        try {
            String value = query.get(key);

            if (key.equals("afterId")) {
                if (!value.matches("0|[1-9][0-9]{0,18}")) {
                    throw new NumberFormatException();
                }
            } else if (!value.matches("[1-9][0-9]{0,18}")) {
                throw new NumberFormatException();
            }

            long number = Long.parseLong(value);

            if (number > max) {
                throw new NumberFormatException();
            }

            return number;
        } catch (NumberFormatException error) {
            throw invalidQuery();
        }
    }

    private static ApiException invalidQuery() {
        return new ApiException(
                400,
                "INVALID_QUERY",
                "Invalid query parameters."
        );
    }
}
