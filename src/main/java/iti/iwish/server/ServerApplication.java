package iti.iwish.server;

import com.sun.net.httpserver.HttpServer;
import iti.iwish.server.common.http.Router;
import iti.iwish.server.features.accounts.AccountsController;
import iti.iwish.server.features.accounts.AccountsService;
import iti.iwish.server.features.chat.ui.ChatController;
import iti.iwish.server.features.gifts.GiftsController;
import iti.iwish.server.features.notifications.NotificationsController;
import iti.iwish.server.features.health.ReadinessController;
import iti.iwish.server.features.health.HealthController;
import iti.iwish.server.features.health.HealthService;
import iti.iwish.server.features.friends.FriendsController;
import iti.iwish.server.features.friends.FriendsService;
import iti.iwish.server.features.personal_wish_list.WishlistController;
import iti.iwish.server.features.profile.ProfileController;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import iti.iwish.server.features.catalog.CatalogController;
import iti.iwish.server.features.catalog.CatalogRepository;
import iti.iwish.server.features.catalog.CatalogService;
import iti.iwish.server.features.contributions.ContributionsController;


public class ServerApplication {
    public static void main(String[] args) throws Exception {
        String host = System.getProperty("iwish.http.host",
                System.getenv().getOrDefault("IWISH_HTTP_HOST", "127.0.0.1"));
        int port = Integer.parseInt(System.getProperty("iwish.http.port",
                System.getenv().getOrDefault("IWISH_HTTP_PORT", "9000")));
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("HTTP port must be between 1 and 65535.");
        }
        HttpServer server = createServer(new InetSocketAddress(host, port));
        Runtime.getRuntime().addShutdownHook(new Thread(() -> stopServer(server)));
        server.start();
        System.out.println("i-Wish HTTP server listening on " + host + ":" + port);
        System.out.println("GET /api/health - press Ctrl+C to stop.");
        // Keep Maven exec:java attached while the HTTP server runs.
        new CountDownLatch(1).await();
    }

    public static HttpServer createServer(InetSocketAddress address) throws IOException {
        HttpServer server = HttpServer.create(address, 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        Router router = new Router()
                .add("GET", "/api/health", new HealthController(new HealthService())::handle)
                .add("GET", "/api/ready", new ReadinessController()::handle);
        new AccountsController(new AccountsService()).registerRoutes(router);
        new NotificationsController().registerRoutes(router);
        new GiftsController().registerRoutes(router);
        new ContributionsController().registerRoutes(router);
        new FriendsController(new FriendsService()).registerRoutes(router);
        new CatalogController(new CatalogService(new CatalogRepository())).registerRoutes(router);
        new WishlistController().registerRoutes(router); 
        new ProfileController().registerRoutes(router);
        new iti.iwish.server.features.home.HomeController().registerRoutes(router);
        new ChatController().registerRoutes(router);
        server.createContext("/", router);
        return server;
    }

    public static void stopServer(HttpServer server) {
        server.stop(0);
        ((ExecutorService) server.getExecutor()).shutdownNow();
    }
}
