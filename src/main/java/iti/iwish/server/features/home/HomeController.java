package iti.iwish.server.features.home;

import com.sun.net.httpserver.HttpExchange;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.http.ApiException;
import iti.iwish.server.common.http.HttpResponses;
import iti.iwish.server.common.http.Router;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

public final class HomeController {
    private final HomeService service;

    public HomeController() { this(new HomeService()); }
    HomeController(HomeService service) { this.service = service; }

    public void registerRoutes(Router router) {
        router.add("GET", "/api/me/home", this::getHome);
    }

    private void getHome(HttpExchange exchange) throws IOException, SQLException {
        long actor = SessionService.requireUser(exchange);
        HttpResponses.send(exchange, 200, service.load(actor, query(exchange)));
    }

    static String query(HttpExchange exchange) {
        return query(exchange.getRequestURI().getRawQuery());
    }

    static String query(String raw) {
        if (raw == null) return null;
        if (!raw.startsWith("q=") || raw.indexOf('&') >= 0) throw invalid();
        String decoded = decode(raw.substring(2)).strip();
        if (decoded.codePointCount(0, decoded.length()) > 80) throw invalid();
        return decoded;
    }

    private static String decode(String raw) {
        try {
            // URLDecoder accepts malformed UTF-8 by replacing bytes; validate first.
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            for (int i = 0; i < raw.length();) {
                char c = raw.charAt(i);
                if (c == '%') {
                    if (i + 2 >= raw.length()) throw invalid();
                    int hi = Character.digit(raw.charAt(i + 1), 16);
                    int lo = Character.digit(raw.charAt(i + 2), 16);
                    if (hi < 0 || lo < 0) throw invalid();
                    bytes.write((hi << 4) | lo); i += 3;
                } else {
                    if (c == '+') { bytes.write(' '); i++; continue; }
                    int cp = raw.codePointAt(i);
                    byte[] encoded = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8);
                    bytes.writeBytes(encoded); i += Character.charCount(cp);
                }
            }
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
        } catch (CharacterCodingException | IllegalArgumentException error) {
            throw invalid();
        }
    }

    private static ApiException invalid() {
        return new ApiException(400, "INVALID_QUERY", "Provide at most one q parameter of up to 80 characters.");
    }
}
