package com.bdquickmart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/** Step 1 stabilization: /ws/tracking accepts only configured origins, never a wildcard. */
@DisplayName("WebSocket allowed origins")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WebSocketOriginIntegrationTest {

    private static final String PRODUCTION_ORIGIN = "https://bdquickmart.vercel.app";

    @LocalServerPort
    private int port;

    private CompletableFuture<WebSocket> connect(String origin) {
        WebSocket.Builder builder = HttpClient.newHttpClient().newWebSocketBuilder();
        if (origin != null) {
            builder.header("Origin", origin);
        }
        return builder.buildAsync(
                URI.create("ws://localhost:" + port + "/ws/tracking"),
                new WebSocket.Listener() { });
    }

    @Test
    @DisplayName("1. Configured production origin can open /ws/tracking")
    void allowedOriginConnects() throws Exception {
        WebSocket socket = connect(PRODUCTION_ORIGIN).get(10, TimeUnit.SECONDS);
        assertNotNull(socket);
        socket.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(5, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("2. Non-browser client without an Origin header can still connect")
    void missingOriginConnects() throws Exception {
        WebSocket socket = connect(null).get(10, TimeUnit.SECONDS);
        assertNotNull(socket);
        socket.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(5, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("3. An unknown origin is rejected")
    void unknownOriginRejected() {
        ExecutionException error = assertThrows(ExecutionException.class,
                () -> connect("https://not-allowed.example").get(10, TimeUnit.SECONDS));
        WebSocketHandshakeException handshake = assertInstanceOf(
                WebSocketHandshakeException.class, error.getCause());
        assertEquals(403, handshake.getResponse().statusCode());
    }
}
