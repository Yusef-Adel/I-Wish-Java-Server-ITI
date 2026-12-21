package iti.iwish.server.features.accounts;

import com.sun.net.httpserver.HttpServer;
import iti.iwish.server.common.http.Router;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.time.LocalDate;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class AccountsValidationTest {
    private HttpServer server;
    private HttpClient client;
    private URI origin;

    @BeforeEach void start() throws Exception {
        Router router = new Router();
        new AccountsController(new AccountsService()).registerRoutes(router);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",router); server.start();
        origin = URI.create("http://127.0.0.1:"+server.getAddress().getPort());
        client = HttpClient.newHttpClient();
    }
    @AfterEach void close() { client.shutdownNow(); server.stop(0); }

    @Test void checksRequiredFieldsActualTypesAndUnknownFieldsBeforeDatabaseAccess() throws Exception {
        for (String json : new String[]{"{}", "{\"username\":42,\"password\":\"long-password-123\"}",
                "{\"username\":\"valid_user\",\"password\":\"long-password-123\",\"userId\":\"1\"}"}) {
            assertEquals(400, post("/api/sessions", json).statusCode(), json);
        }
        assertEquals(400, post("/api/accounts", "{\"username\":\"valid_user\",\"email\":\"bad email\",\"displayName\":\"Name\",\"password\":\"long-password-123\",\"birthDate\":\"2000-02-29\"}").statusCode());
        assertEquals(400, post("/api/sessions?extra=1", "{}").statusCode());
        var invalidLogin=post("/api/sessions", "{\"username\":\"invalid space\",\"password\":\"short\"}");
        assertEquals(401,invalidLogin.statusCode());
        assertTrue(invalidLogin.body().contains("Username or password is incorrect."));
    }
    @Test void registrationAcceptsEightCodePointsAndRejectsSeven() throws Exception {
        var service = new AccountsService(new AccountsRepository() {
            @Override
            public Account create(String username, String email, String displayName, String passwordHash, LocalDate birthDate) {
                assertTrue(passwordHash.startsWith("pbkdf2-sha256$"));
                assertEquals(LocalDate.of(2000, 2, 29), birthDate);
                return new Account("1", username, email, displayName);
            }
        });

        assertThrows(iti.iwish.server.common.http.ApiException.class,
                () -> service.register("valid_user", "user@example.test", "Name", "123456😀", "2000-02-29"));
        assertEquals("1", service.register("valid_user", "user@example.test", "Name", "1234567😀", "2000-02-29").id());
    }

    @Test void signupRequiresValidStringBirthDateBeforeDatabaseAccess() throws Exception {
        String prefix = "{\"username\":\"valid_user\",\"email\":\"user@example.test\",\"displayName\":\"Name\",\"password\":\"long-password-123\"";
        for (String suffix : new String[]{"}", ",\"birthDate\":null}", ",\"birthDate\":42}",
                ",\"birthDate\":\"1900-02-29\"}", ",\"birthDate\":\"1899-12-31\"}",
                ",\"birthDate\":\"" + LocalDate.now().plusDays(1) + "\"}"}) {
            var response = post("/api/accounts", prefix + suffix);
            assertEquals(400, response.statusCode(), suffix);
            assertTrue(response.body().contains("VALIDATION_ERROR"), suffix);
        }
        assertEquals(LocalDate.of(2000, 2, 29), AccountsService.birthDate("2000-02-29"));
        assertEquals(LocalDate.of(1900, 1, 1), AccountsService.birthDate("1900-01-01"));
        assertEquals(LocalDate.now(), AccountsService.birthDate(LocalDate.now().toString()));
    }
    @Test void rejectsMissingMalformedAndRepeatedBearerHeadersWithoutDatabaseAccess() throws Exception {
        for (String header : new String[]{"", "Bearer short", "Basic abc", "Bearer "+"x".repeat(44)}) {
            var request = HttpRequest.newBuilder(origin.resolve("/api/me"));
            if (!header.isEmpty()) request.header("Authorization",header);
            var response = client.send(request.build(),HttpResponse.BodyHandlers.ofString());
            assertEquals(401,response.statusCode());
            assertEquals("Bearer",response.headers().firstValue("WWW-Authenticate").orElseThrow());
        }
        var repeated=HttpRequest.newBuilder(origin.resolve("/api/me"))
                .header("Authorization","Bearer "+"a".repeat(43)).header("Authorization","Bearer "+"b".repeat(43)).build();
        assertEquals(401,client.send(repeated,HttpResponse.BodyHandlers.ofString()).statusCode());
    }
    private HttpResponse<String> post(String path,String body) throws Exception {
        return client.send(HttpRequest.newBuilder(origin.resolve(path)).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
    }
}
