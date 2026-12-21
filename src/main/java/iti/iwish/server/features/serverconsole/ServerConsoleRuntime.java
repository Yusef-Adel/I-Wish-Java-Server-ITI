package iti.iwish.server.features.serverconsole;

import com.sun.net.httpserver.HttpServer;
import iti.iwish.server.ServerApplication;
import java.io.IOException;
import java.net.Inet6Address;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Owns the listener started by the desktop console. Call from one background thread. */
final class ServerConsoleRuntime implements AutoCloseable {
    private static final Duration CHECK_TIMEOUT = Duration.ofSeconds(9);
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();
    private HttpServer listener;
    private URI localOrigin;

    record Binding(String host, int port) {}
    record Status(String http, String database) {}

    boolean isRunning() {
        return listener != null;
    }

    Binding start(String host, int port) throws IOException {
        if (isRunning()) throw new IllegalStateException("The server is already running.");
        InetSocketAddress address = new InetSocketAddress(host, port);
        if (address.isUnresolved()) throw new IOException("The bind address could not be resolved.");

        HttpServer candidate = ServerApplication.createServer(address);
        try {
            InetSocketAddress bound = candidate.getAddress();
            localOrigin = localOrigin(bound);
            candidate.start();
            listener = candidate;
            return new Binding(host, bound.getPort());
        } catch (RuntimeException | IOException failure) {
            ServerApplication.stopServer(candidate);
            throw failure;
        }
    }

    void stop() {
        if (!isRunning()) return;
        ServerApplication.stopServer(listener);
        listener = null;
        localOrigin = null;
    }

    Status check() throws InterruptedException {
        if (!isRunning()) throw new IllegalStateException("Start the server before checking it.");
        try {
            if (getStatus("/api/health") != 200) return new Status("Unexpected response", "Not checked");
        } catch (IOException failure) {
            return new Status("Unreachable", "Not checked");
        }
        try {
            return new Status("Reachable", switch (getStatus("/api/ready")) {
                case 200 -> "Ready";
                case 503 -> "Unavailable";
                default -> "Unexpected response";
            });
        } catch (IOException failure) {
            return new Status("Reachable", "Check timed out or failed");
        }
    }

    private int getStatus(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(localOrigin.resolve(path))
                .timeout(CHECK_TIMEOUT)
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static URI localOrigin(InetSocketAddress bound) throws IOException {
        var address = bound.getAddress();
        String host = address.getHostAddress();
        if (address.isAnyLocalAddress()) host = address instanceof Inet6Address ? "::1" : "127.0.0.1";
        try {
            return new URI("http", null, host, bound.getPort(), null, null, null);
        } catch (URISyntaxException failure) {
            throw new IOException("The bound address cannot be checked over HTTP.", failure);
        }
    }

    @Override
    public void close() {
        try {
            stop();
        } finally {
            client.close();
        }
    }
}
