package com.messaging.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import com.messaging.Server;

/**
 * Registers the WebSocket endpoints.
 *
 *   ws://<laptop-ip>:8080/ws         -> Protocol 1, JSON
 *   ws://<laptop-ip>:8080/ws/custom  -> Protocol 2, CSP/1
 *
 * Both go to the same {@link Server} handler, which picks the codec from the path.
 * Also enables @Scheduled so ServerStatistics can compute per-second rates.
 */
@Configuration
@EnableWebSocket
@EnableScheduling
public class WebSocketConfig implements WebSocketConfigurer {

    private final Server server;

    public WebSocketConfig(Server server) {
        this.server = server;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(server, "/ws", "/ws/custom")
                // phones on the LAN load the page from the laptop's IP; allow any origin
                .setAllowedOriginPatterns("*");
    }
}
