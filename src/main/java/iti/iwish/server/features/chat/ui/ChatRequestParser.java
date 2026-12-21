package iti.iwish.server.features.chat.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import iti.iwish.server.common.http.HttpRequests;
import iti.iwish.server.common.http.Router;
import iti.iwish.server.features.chat.logic.ChatErrors;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Reads chat requests exactly as HTTP_API.md describes them. Unknown or missing fields and query
 * parameters are 400, so the services only ever receive clean values.
 */
final class ChatRequestParser {

    /** Body of POST /api/conversations/{id}/messages. */
    record NewMessage(String clientMessageId, String body) {}

    /** ?afterId=&limit= on list routes. afterId 0 means "from the start". */
    record PageRequest(long afterId, int limit) {}

    private static final String ID = "[1-9][0-9]{0,18}";
    private static final String CLIENT_MESSAGE_ID = "[A-Za-z0-9_-]{1,64}";
    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 100;
    private static final int CONVERSATION_ID_SEGMENT = 3;  // /api/conversations/{id}
    private static final int WISH_ITEM_ID_SEGMENT = 3;     // /api/wish-items/{id}/secret-conversation
    private static final int MESSAGE_ID_SEGMENT = 5;       // /api/conversations/{id}/messages/{messageId}

    private ChatRequestParser() {}

    static long conversationId(HttpExchange exchange) {
        return Router.id(exchange, CONVERSATION_ID_SEGMENT);
    }

    static long messageId(HttpExchange exchange) {
        return Router.id(exchange, MESSAGE_ID_SEGMENT);
    }

    static long wishItemId(HttpExchange exchange) {
        return Router.id(exchange, WISH_ITEM_ID_SEGMENT);
    }

    /** Body {} (secret chat join takes no fields). */
    static void emptyBody(HttpExchange exchange) throws IOException {
        jsonBody(exchange, Set.of());
    }

    /** Body {"lastReadMessageId":"19"}. */
    static long lastReadMessageId(HttpExchange exchange) throws IOException {
        JsonObject body = jsonBody(exchange, Set.of("lastReadMessageId"));
        return idField(body, "lastReadMessageId");
    }

    /** Body {"friendUserId":"3"}. */
    static long friendUserId(HttpExchange exchange) throws IOException {
        JsonObject body = jsonBody(exchange, Set.of("friendUserId"));
        return idField(body, "friendUserId");
    }

    /** Body {"clientMessageId":"<UUID>","body":"..."}. The text itself is checked later by MessageBody. */
    static NewMessage newMessage(HttpExchange exchange) throws IOException {
        JsonObject body = jsonBody(exchange, Set.of("clientMessageId", "body"));
        return new NewMessage(clientMessageId(body), stringField(body, "body"));
    }

    static PageRequest pageRequest(HttpExchange exchange) {
        Map<String, String> query = queryParams(exchange);
        long afterId = number(query, "afterId", 0, Long.MAX_VALUE);
        int limit = (int) number(query, "limit", DEFAULT_LIMIT, MAX_LIMIT);
        return new PageRequest(afterId, limit);
    }

    private static JsonObject jsonBody(HttpExchange exchange, Set<String> fields) throws IOException {
        HttpRequests.noQuery(exchange);
        JsonObject body = HttpRequests.jsonObject(exchange);
        if (!fields.equals(body.keySet())) {
            throw ChatErrors.invalid("Provide exactly the required fields: " + String.join(", ", fields.stream().sorted().toList()) + ".");
        }
        return body;
    }

    private static String clientMessageId(JsonObject body) {
        String value = stringField(body, "clientMessageId");
        if (!value.matches(CLIENT_MESSAGE_ID)) {
            throw ChatErrors.invalid("clientMessageId must be 1–64 letters, digits, '-' or '_'.");
        }
        return value;
    }

    private static String stringField(JsonObject body, String name) {
        JsonElement value = body.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw ChatErrors.invalid(name + " must be a string.");
        }
        return value.getAsString();
    }

    /** IDs are decimal strings in JSON, e.g. "3"; numbers or out-of-range values are rejected. */
    private static long idField(JsonObject body, String name) {
        String value = stringField(body, name);
        try {
            if (!value.matches(ID)) throw new NumberFormatException();
            return Long.parseLong(value);
        } catch (NumberFormatException error) {
            throw ChatErrors.invalid(name + " must be a positive ID string.");
        }
    }

    /** Only afterId and limit, each at most once. */
    private static Map<String, String> queryParams(HttpExchange exchange) {
        Map<String, String> result = new HashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();
        if (raw == null) return result;
        try {
            for (String pair : raw.split("&", -1)) addQueryParam(result, pair);
            return result;
        } catch (IllegalArgumentException malformedEncoding) {
            throw ChatErrors.invalidQuery("Invalid query parameters.");
        }
    }

    private static void addQueryParam(Map<String, String> params, String pair) {
        String[] pieces = pair.split("=", -1);
        if (pieces.length != 2) throw ChatErrors.invalidQuery("Invalid query parameters.");
        String key = URLDecoder.decode(pieces[0], StandardCharsets.UTF_8);
        String value = URLDecoder.decode(pieces[1], StandardCharsets.UTF_8);
        boolean allowed = key.equals("afterId") || key.equals("limit");
        if (!allowed || params.putIfAbsent(key, value) != null) {
            throw ChatErrors.invalidQuery("Only afterId and limit are allowed, once each.");
        }
    }

    private static long number(Map<String, String> query, String key, long fallback, long max) {
        if (!query.containsKey(key)) return fallback;
        try {
            String value = query.get(key);
            if (!value.matches(ID)) throw new NumberFormatException();
            long number = Long.parseLong(value);
            if (number > max) throw new NumberFormatException();
            return number;
        } catch (NumberFormatException error) {
            throw ChatErrors.invalidQuery("Invalid " + key + ".");
        }
    }
}
