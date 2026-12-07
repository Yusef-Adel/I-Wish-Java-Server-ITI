package iti.iwish.server.features.health;

import com.sun.net.httpserver.HttpExchange;
import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.HttpResponses;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

public final class ReadinessController {
    public void handle(HttpExchange exchange) throws SQLException, IOException {
        try (var connection = Database.openConnection();
             var statement = connection.prepareStatement("SELECT version FROM schema_version WHERE version = 1");
             var result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("Schema version 1 is missing");
            HttpResponses.send(exchange, 200, Map.of("status", "ready", "database", "ok", "schemaVersion", 1));
        }
    }
}
