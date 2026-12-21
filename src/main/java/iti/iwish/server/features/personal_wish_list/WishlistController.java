package iti.iwish.server.features.personal_wish_list;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.http.ApiException;
import iti.iwish.server.common.http.HttpRequests;
import iti.iwish.server.common.http.HttpResponses;
import iti.iwish.server.common.http.Router;
import iti.iwish.server.features.personal_wish_list.WishlistRepository.WishItem;
import iti.iwish.server.features.personal_wish_list.WishlistRepository.WishList;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public class WishlistController {
    private final WishlistService service;

    public WishlistController() {
        this(new WishlistService());
    }

    public WishlistController(WishlistService service) {
        this.service = service;
    }

    public void registerRoutes(Router router) {
        router.add("GET", "/api/me/wishlist", this::getList)
                .add("POST", "/api/me/wishlist", this::createList)
                .add("PUT", "/api/me/wishlist", this::renameList)
                .add("DELETE", "/api/me/wishlist", this::deleteList)
                .add("GET", "/api/me/wishlist/items", this::listItems)
                .add("POST", "/api/me/wishlist/items", this::addItem)
                .add("PUT", "/api/me/wishlist/items/{id}", this::updateItem)
                .add("DELETE", "/api/me/wishlist/items/{id}", this::removeItem)
                .add("GET", "/api/friends/{friendUserId}/wishlist", this::getFriendList)
                .add("GET", "/api/friends/{friendUserId}/wishlist/items", this::listFriendItems);
    }

    private void getFriendList(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        HttpRequests.noQuery(exchange);
        long friendUserId = Router.id(exchange, 3);
        HttpResponses.send(exchange, 200, listJson(service.getFriendList(actor, friendUserId)));
    }

    private void listFriendItems(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        long friendUserId = Router.id(exchange, 3);
        Map<String, String> query = parseQuery(exchange);
        WishlistService.ItemsPage page = service.listFriendItems(actor, friendUserId, afterId(query), limit(query));

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("items", page.items().stream().map(WishlistController::itemJson).toList());
        response.put("nextAfterId", page.nextAfterId());
        HttpResponses.send(exchange, 200, response);
    }

    // ---------- Wish list ----------

    private void getList(HttpExchange exchange) throws IOException, SQLException {
        long user = SessionService.requireUser(exchange);
        HttpRequests.noQuery(exchange);
        HttpResponses.send(exchange, 200, listJson(service.getList(user)));
    }

    private void createList(HttpExchange exchange) throws IOException, SQLException {
        long user = SessionService.requireUser(exchange);
        HttpRequests.noQuery(exchange);
        WishList list = service.createList(user, string(body(exchange, Set.of("title")), "title"));
        exchange.getResponseHeaders().set("Location", "/api/me/wishlist");
        HttpResponses.send(exchange, 201, listJson(list));
    }

    private void renameList(HttpExchange exchange) throws IOException, SQLException {
        long user = SessionService.requireUser(exchange);
        HttpRequests.noQuery(exchange);
        HttpResponses.send(exchange, 200, listJson(service.renameList(user, string(body(exchange, Set.of("title")), "title"))));
    }

    private void deleteList(HttpExchange exchange) throws IOException, SQLException {
        long user = SessionService.requireUser(exchange);
        HttpRequests.noQuery(exchange);
        service.deleteList(user);
        HttpResponses.send(exchange, 204, null);
    }

    // ---------- Wish items ----------

    private void listItems(HttpExchange exchange) throws IOException, SQLException {
        long user = SessionService.requireUser(exchange);
        Map<String, String> query = parseQuery(exchange);
        WishlistService.ItemsPage page = service.listItems(user, afterId(query), limit(query));

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("items", page.items().stream().map(WishlistController::itemJson).toList());
        response.put("nextAfterId", page.nextAfterId());
        HttpResponses.send(exchange, 200, response);
    }

    private void addItem(HttpExchange exchange) throws IOException, SQLException {
        long user = SessionService.requireUser(exchange);
        HttpRequests.noQuery(exchange);
        JsonObject body = body(exchange, Set.of("catalogItemId", "note", "priority"), Set.of("catalogItemId"));
        String note = body.has("note") ? string(body, "note") : "";
        int priority = body.has("priority") ? priority(body) : 0;
        WishItem item = service.addItem(user, positiveId(string(body, "catalogItemId")), note, priority);
        exchange.getResponseHeaders().set("Location", "/api/wish-items/" + item.id());
        HttpResponses.send(exchange, 201, itemJson(item));
    }

    private void updateItem(HttpExchange exchange) throws IOException, SQLException {
        long user = SessionService.requireUser(exchange);
        HttpRequests.noQuery(exchange);
        long itemId = Router.id(exchange, 5);
        JsonObject body = body(exchange, Set.of("note", "priority"), Set.of());
        if (body.isEmpty()) throw new ApiException(400, "VALIDATION_ERROR", "Send a note, a priority or both.");
        String note = body.has("note") ? string(body, "note") : null;
        Integer priority = body.has("priority") ? priority(body) : null;
        HttpResponses.send(exchange, 200, itemJson(service.updateItem(user, itemId, note, priority)));
    }

    private void removeItem(HttpExchange exchange) throws IOException, SQLException {
        long user = SessionService.requireUser(exchange);
        HttpRequests.noQuery(exchange);
        service.removeItem(user, Router.id(exchange, 5));
        HttpResponses.send(exchange, 204, null);
    }

    // ---------- JSON shapes ----------

    private static Map<String, Object> listJson(WishList list) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("id", String.valueOf(list.id()));
        json.put("ownerId", String.valueOf(list.ownerId()));
        json.put("title", list.title());
        return json;
    }

    private static Map<String, Object> itemJson(WishItem item) {
        Map<String, Object> catalogItem = new LinkedHashMap<>();
        catalogItem.put("id", item.catalogItemId());
        catalogItem.put("name", item.catalogName());
        if (item.imageUrl() != null && !item.imageUrl().isBlank()) catalogItem.put("imageUrl", item.imageUrl());

        Map<String, Object> json = new LinkedHashMap<>();
        json.put("id", String.valueOf(item.id()));
        json.put("wishlistId", String.valueOf(item.wishlistId()));
        json.put("catalogItem", catalogItem);
        json.put("note", item.note());
        json.put("priority", item.priority());
        json.put("targetAmount", item.target().setScale(2).toPlainString());
        json.put("fundedAmount", item.funded().setScale(2).toPlainString());
        json.put("remainingAmount", WishlistService.remaining(item).setScale(2).toPlainString());
        json.put("currency", item.currency());
        json.put("status", item.status());
        return json;
    }

    // ---------- Request helpers ----------

    private static JsonObject body(HttpExchange exchange, Set<String> fields) throws IOException {
        return body(exchange, fields, fields);
    }

    /** The body may only use `allowed` fields and must contain every `required` one. */
    private static JsonObject body(HttpExchange exchange, Set<String> allowed, Set<String> required) throws IOException {
        JsonObject body = HttpRequests.jsonObject(exchange);
        if (!allowed.containsAll(body.keySet()) || !body.keySet().containsAll(required)) {
            throw new ApiException(400, "VALIDATION_ERROR", "The request body contains invalid fields.");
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

    /** priority is a JSON whole number; the service checks it is 0 to 5. */
    private static int priority(JsonObject body) {
        var value = body.get("priority");
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                || !value.getAsString().matches("[0-9]{1,2}")) {
            throw new ApiException(400, "VALIDATION_ERROR", "priority must be a whole number from 0 to 5.");
        }
        return value.getAsInt();
    }

    private static long positiveId(String value) {
        if (!value.matches("[1-9][0-9]{0,18}")) throw new ApiException(400, "INVALID_ID", "Invalid catalog item ID.");
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException error) {
            throw new ApiException(400, "INVALID_ID", "Invalid catalog item ID.");
        }
    }

    private static Map<String, String> parseQuery(HttpExchange exchange) {
        Map<String, String> result = new HashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();
        if (raw == null) return result;
        for (String pair : raw.split("&", -1)) {
            String[] pieces = pair.split("=", -1);
            if (pieces.length != 2) throw invalidQuery();
            String key = URLDecoder.decode(pieces[0], StandardCharsets.UTF_8);
            if (!Set.of("afterId", "limit").contains(key) || result.put(key, pieces[1]) != null) throw invalidQuery();
        }
        return result;
    }

    private static long afterId(Map<String, String> query) {
        String value = query.get("afterId");
        if (value == null) return 0;
        if (!value.matches("0|[1-9][0-9]{0,17}")) throw invalidQuery();
        return Long.parseLong(value);
    }

    private static int limit(Map<String, String> query) {
        String value = query.get("limit");
        if (value == null) return 50;
        if (!value.matches("[1-9][0-9]{0,2}") || Integer.parseInt(value) > 100) throw invalidQuery();
        return Integer.parseInt(value);
    }

    private static ApiException invalidQuery() {
        return new ApiException(400, "INVALID_QUERY", "Provide a valid afterId and a limit from 1 to 100.");
    }
}
