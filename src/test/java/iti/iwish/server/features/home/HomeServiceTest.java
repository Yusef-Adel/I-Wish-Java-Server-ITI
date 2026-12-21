package iti.iwish.server.features.home;

import iti.iwish.server.common.http.ApiException;
import iti.iwish.server.common.http.Router;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HomeServiceTest {
    @Test void birthdayYearBoundaryAndLeapDay() {
        assertEquals(1, HomeService.daysUntil(LocalDate.of(2000, 1, 1), LocalDate.of(2026, 12, 31)));
        assertEquals(0, HomeService.daysUntil(LocalDate.of(2000, 2, 29), LocalDate.of(2026, 2, 28)));
        assertEquals(364, HomeService.daysUntil(LocalDate.of(2000, 2, 29), LocalDate.of(2026, 3, 1)));
        assertEquals(1, HomeService.daysUntil(LocalDate.of(2000, 2, 29), LocalDate.of(2028, 2, 28)));
    }

    @Test void strictQueryAndTrim() {
        assertNull(HomeController.query((String) null));
        assertEquals("Omar + %", HomeController.query("q=%20Omar+%2B+%25%20"));
        assertEquals("", HomeController.query("q=%20"));
        assertEquals("a".repeat(80), HomeController.query("q=" + "a".repeat(80)));
        for (String invalid : new String[] {"x=a", "q=a&q=b", "q=%ZZ", "q=%C3%28", "q=" + "a".repeat(81), ""}) {
            assertThrows(ApiException.class, () -> HomeController.query(invalid), invalid);
        }
    }

    @Test void routeRequiresSessionAndOnlyAllowsGet() throws Exception {
        Router router = new Router(); new HomeController().registerRoutes(router);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", router); server.start();
        try (HttpClient http = HttpClient.newHttpClient()) {
            URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/api/me/home");
            assertEquals(401, http.send(HttpRequest.newBuilder(uri).GET().build(),
                    HttpResponse.BodyHandlers.ofString()).statusCode());
            assertEquals(405, http.send(HttpRequest.newBuilder(uri).POST(HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.ofString()).statusCode());
        } finally {
            server.stop(0);
            ((java.util.concurrent.ExecutorService) server.getExecutor()).shutdownNow();
        }
    }
}
