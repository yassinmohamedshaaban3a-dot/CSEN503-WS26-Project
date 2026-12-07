package com.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * The WebSocket server. Spring (with its built-in Tomcat) accepts the TCP connections
 * and calls the methods below, one call for each thing that happens on a connection.
 */
@Component
public class Server extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(Server.class);

    /** A phone connected: the TCP connection and the WebSocket handshake are done. */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        log.info("Client connected: {}", session.getId());
    }

    /** The connection ended: the user left, the Wi-Fi dropped, the tab was closed ... */
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        log.info("Client disconnected: {} (code {})", session.getId(), status.getCode());
    }
}
