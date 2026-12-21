package iti.iwish.server.features.profile;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.http.ApiException;
import iti.iwish.server.common.http.HttpRequests;
import iti.iwish.server.common.http.HttpResponses;
import iti.iwish.server.common.http.Router;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Base64;
import java.util.Map;
import java.util.Set;

public final class ProfileController {
    private final ProfileService service;
    public ProfileController() { this(new ProfileService()); }
    public ProfileController(ProfileService service) { this.service = service; }

    public void registerRoutes(Router router) {
        router.add("GET", "/api/me/profile", this::get)
                .add("PUT", "/api/me/profile", this::update)
                .add("GET", "/api/me/profile/photo", this::photo)
                .add("PUT", "/api/me/profile/photo", this::uploadPhoto)
                .add("DELETE", "/api/me/profile/photo", this::deletePhoto)
                .add("POST", "/api/me/profile/password", this::changePassword);
    }
    private void get(HttpExchange exchange) throws SQLException, IOException {
        long actor = SessionService.requireUser(exchange); HttpRequests.noQuery(exchange);
        HttpResponses.send(exchange, 200, service.get(actor));
    }
    private void update(HttpExchange exchange) throws SQLException, IOException {
        long actor = SessionService.requireUser(exchange); HttpRequests.noQuery(exchange);
        JsonObject body = body(exchange, Set.of("displayName", "phone", "birthDate"));
        HttpResponses.send(exchange, 200, service.update(actor, string(body, "displayName"), nullableString(body, "phone"), nullableString(body, "birthDate")));
    }
    private void photo(HttpExchange exchange) throws SQLException, IOException {
        long actor = SessionService.requireUser(exchange); HttpRequests.noQuery(exchange);
        var photo = service.photo(actor);
        HttpResponses.send(exchange, 200, Map.of("contentType", photo.contentType(), "data", Base64.getEncoder().encodeToString(photo.bytes())));
    }
    private void uploadPhoto(HttpExchange exchange) throws SQLException, IOException {
        long actor = SessionService.requireUser(exchange); HttpRequests.noQuery(exchange);
        JsonObject body = body(exchange, Set.of("contentType", "data"));
        service.uploadPhoto(actor, string(body, "contentType"), string(body, "data"));
        HttpResponses.send(exchange, 204, null);
    }
    private void deletePhoto(HttpExchange exchange) throws SQLException, IOException {
        long actor = SessionService.requireUser(exchange); HttpRequests.noQuery(exchange);
        service.deletePhoto(actor); HttpResponses.send(exchange, 204, null);
    }
    private void changePassword(HttpExchange exchange) throws SQLException, IOException {
        long actor = SessionService.requireUser(exchange); HttpRequests.noQuery(exchange);
        JsonObject body = body(exchange, Set.of("currentPassword", "newPassword"));
        service.changePassword(actor, string(body, "currentPassword"), string(body, "newPassword"));
        HttpResponses.send(exchange, 204, null);
    }
    private static JsonObject body(HttpExchange exchange, Set<String> fields) throws IOException {
        JsonObject body = HttpRequests.jsonObject(exchange);
        if (!body.keySet().equals(fields)) throw new ApiException(400, "VALIDATION_ERROR", "Provide exactly the required fields: " + String.join(", ", fields) + ".");
        return body;
    }
    private static String string(JsonObject body, String name) {
        var value = body.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new ApiException(400, "VALIDATION_ERROR", name + " must be a string.");
        return value.getAsString();
    }
    private static String nullableString(JsonObject body, String name) {
        return body.get(name).isJsonNull() ? null : string(body, name);
    }
}
