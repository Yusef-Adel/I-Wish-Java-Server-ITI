package iti.iwish.server.features.serverconsole;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ServerConsoleRuntimeTest {
    @Test
    void startsChecksStopsAndRestartsAnOwnedListener() throws Exception {
        try (var runtime = new ServerConsoleRuntime()) {
            assertFalse(runtime.isRunning());
            var first = runtime.start("127.0.0.1", 0);
            assertEquals("127.0.0.1", first.host());
            assertTrue(first.port() > 0);
            assertTrue(runtime.isRunning());
            assertEquals("Reachable", runtime.check().http());
            assertThrows(IllegalStateException.class, () -> runtime.start("127.0.0.1", 0));
            runtime.stop();
            runtime.stop();
            assertFalse(runtime.isRunning());
            assertThrows(IllegalStateException.class, runtime::check);
            runtime.start("127.0.0.1", first.port());
            assertEquals("Reachable", runtime.check().http());
        }
    }

    @Test
    void failedBindLeavesRuntimeStoppedAndUsable() throws Exception {
        try (var port = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var runtime = new ServerConsoleRuntime()) {
            assertThrows(IOException.class, () -> runtime.start("127.0.0.1", port.getLocalPort()));
            assertFalse(runtime.isRunning());
            runtime.start("127.0.0.1", 0);
            assertTrue(runtime.isRunning());
        }
    }

    @Test
    void wildcardListenerCanBeCheckedLocally() throws Exception {
        try (var runtime = new ServerConsoleRuntime()) {
            runtime.start("0.0.0.0", 0);
            assertEquals("Reachable", runtime.check().http());
        }
    }
}
