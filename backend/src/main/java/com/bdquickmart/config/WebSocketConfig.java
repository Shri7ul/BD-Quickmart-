package com.bdquickmart.config;

import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * WebSocket endpoint registration.
 *
 * <p>The live-tracking handler is introduced in Goal 08; this goal only
 * reserves and exposes the endpoint path so that the transport is wired and
 * reachable from the start. Allowed origins are the same explicit list used
 * by HTTP CORS ({@code app.cors.allowed-origins}); a wildcard is never used.
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    /** WebSocket endpoint used for order tracking and rider location updates. */
    public static final String TRACKING_PATH = "/ws/tracking";

    private final List<String> allowedOrigins;

    public WebSocketConfig(AppProperties appProperties) {
        List<String> configured = appProperties.cors() == null
                ? null
                : appProperties.cors().allowedOrigins();
        this.allowedOrigins = configured == null
                ? WebConfig.DEFAULT_ALLOWED_ORIGINS
                : List.copyOf(configured);
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(new NoopTrackingHandler(), TRACKING_PATH)
                .setAllowedOrigins(allowedOrigins.toArray(String[]::new));
    }
}
