package com.messaging.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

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

    // The default limit is only 8 KB, and a longer frame closes the connection.
    // Arabic text and encrypted messages grow a lot on the way, so allow much more.
    private static final int MAX_FRAME_SIZE = 128 * 1024;

    private final Server server;

    public WebSocketConfig(Server server) {
        this.server = server;
    }

    /** Raises the size of the largest message the server accepts. */
    @Bean
    public ServletServerContainerFactoryBean webSocketLimits() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(MAX_FRAME_SIZE);
        return container;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // The phones load the page from the laptop's IP address, so any origin is allowed.
        registry.addHandler(server, "/ws", "/ws/custom").setAllowedOriginPatterns("*");
    }
}
