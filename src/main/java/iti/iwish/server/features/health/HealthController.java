package iti.iwish.server.features.health;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import iti.iwish.server.common.http.HttpResponses;
import java.io.IOException;

public class HealthController implements HttpHandler {
    private final HealthService service;

    public HealthController(HealthService service) {
        this.service = service;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        HttpResponses.sendJson(exchange, 200, service.statusJson());
    }
}
