package iti.iwish.server.features.accounts;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.http.ApiException;
import iti.iwish.server.common.http.HttpRequests;
import iti.iwish.server.common.http.HttpResponses;
import iti.iwish.server.common.http.Router;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class AccountsController {
    private final AccountsService service;
    public AccountsController(AccountsService service) { this.service = service; }

    public void registerRoutes(Router router) {
        router.add("POST", "/api/accounts", this::register)
                .add("POST", "/api/sessions", this::login)
                .add("GET", "/api/me", this::me)
                .add("DELETE", "/api/session", this::logout)
                .add("GET", "/api/users", this::search);
    }

    private void register(HttpExchange exchange) throws IOException, SQLException {
        HttpRequests.noQuery(exchange);
        JsonObject body = body(exchange, Set.of("username", "email", "displayName", "password", "birthDate"));
        Account user = service.register(string(body,"username"),string(body,"email"),string(body,"displayName"),string(body,"password"),string(body,"birthDate"));
        exchange.getResponseHeaders().set("Location", "/api/me");
        HttpResponses.send(exchange, 201, user);
    }

    private void login(HttpExchange exchange) throws IOException, SQLException {
        HttpRequests.noQuery(exchange);
        JsonObject body = body(exchange, Set.of("username", "password"));
        AccountsService.LoginResult result = service.login(string(body,"username"),string(body,"password"));
        exchange.getResponseHeaders().set("Location", "/api/session");
        HttpResponses.send(exchange, 201, Map.of("token",result.session().token(),"expiresAt",result.session().expiresAt().toString(),"user",result.user()));
    }

    private void me(HttpExchange exchange) throws SQLException, IOException {
        long actor = SessionService.requireUser(exchange); HttpRequests.noQuery(exchange);
        HttpResponses.send(exchange, 200, service.currentUser(actor));
    }

    private void logout(HttpExchange exchange) throws SQLException, IOException {
        HttpRequests.noQuery(exchange); SessionService.revoke(exchange); HttpResponses.send(exchange,204,null);
    }

    private void search(HttpExchange exchange) throws SQLException, IOException {
        SessionService.requireUser(exchange);
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null || !query.startsWith("username=") || query.indexOf('&') >= 0) throw new ApiException(400,"INVALID_QUERY","Provide only the username query parameter.");
        String username;
        try { username = URLDecoder.decode(query.substring(9), StandardCharsets.UTF_8); }
        catch (IllegalArgumentException error) { throw new ApiException(400,"INVALID_QUERY","Invalid username query encoding."); }
        var user = service.search(username);
        List<Map<String,String>> users = user.map(u -> List.of(Map.of("id",u.id(),"username",u.username(),"displayName",u.displayName()))).orElse(List.of());
        HttpResponses.send(exchange,200,Map.of("items",users));
    }

    private static JsonObject body(HttpExchange exchange, Set<String> fields) throws IOException {
        JsonObject body = HttpRequests.jsonObject(exchange);
        if (!fields.equals(body.keySet())) throw new ApiException(400,"VALIDATION_ERROR","Provide exactly the required fields: " + String.join(", ", fields) + ".");
        return body;
    }

    private static String string(JsonObject body,String name) {
        var value = body.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new ApiException(400,"VALIDATION_ERROR",name + " must be a string.");
        return value.getAsString();
    }
}
