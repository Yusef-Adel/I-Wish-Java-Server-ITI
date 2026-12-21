package iti.iwish.server.common.http;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

public final class HttpRequests {
    public static final int MAX_JSON_BYTES = 65_536;
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private HttpRequests() {}

    /** Reject unsupported query parameters consistently across feature boundaries. */
    public static void noQuery(HttpExchange exchange) {
        if (exchange.getRequestURI().getRawQuery() != null) {
            throw new ApiException(400, "INVALID_QUERY", "This endpoint accepts no query parameters.");
        }
    }

    public static JsonObject jsonObject(HttpExchange exchange) throws IOException {
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        if (type == null || !type.split(";", 2)[0].trim().equalsIgnoreCase("application/json")) {
            throw new ApiException(415, "UNSUPPORTED_MEDIA_TYPE", "Use application/json encoded as UTF-8.");
        }
        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_JSON_BYTES + 1);
        if (bytes.length > MAX_JSON_BYTES) {
            throw new ApiException(413, "PAYLOAD_TOO_LARGE", "JSON body exceeds 65536 bytes.");
        }
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            JsonObject body = JSON.fromJson(text, JsonObject.class);
            if (body == null) throw new JsonParseException("Expected object");
            return body;
        } catch (JsonParseException | CharacterCodingException exception) {
            throw new ApiException(400, "INVALID_JSON", "Provide one valid UTF-8 JSON object.");
        }
    }
}
