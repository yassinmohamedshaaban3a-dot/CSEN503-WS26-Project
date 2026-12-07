package com.messaging.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import com.messaging.Server;

/**
 * Tells Spring which WebSocket address is handled by which class.
 *
 *     ws://<laptop-ip>:8080/ws          ->  Server, messages written as JSON
 *     ws://<laptop-ip>:8080/ws/custom   ->  Server, messages written as CSP/1
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final Server server;

    public WebSocketConfig(Server server) {
        this.server = server;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // The phones load the page from the laptop's IP address, so any origin is allowed.
        registry.addHandler(server, "/ws", "/ws/custom").setAllowedOriginPatterns("*");
    }
}
