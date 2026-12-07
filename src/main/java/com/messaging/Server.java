package com.messaging;

import java.net.URI;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.messaging.messaging.ClientManager;
import com.messaging.messaging.ClientManager.Client;
import com.messaging.messaging.MessageRouter;
import com.messaging.protocol.CustomProtocol;
import com.messaging.protocol.JsonProtocol;
import com.messaging.protocol.Message;
import com.messaging.statistics.ServerStatistics;

/**
 * The WebSocket server. Spring (with its built-in Tomcat) accepts the TCP connections
 * and calls the methods below, one call for each thing that happens on a connection.
 */
@Component
public class Server extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(Server.class);

    // The two ways a client can write its messages. Which one is used depends on the address
    // the client connected to: /ws is JSON, /ws/custom is CSP/1.
    private final Message.Protocol json = new JsonProtocol();
    private final Message.Protocol custom = new CustomProtocol();

    private final ClientManager clients;
    private final MessageRouter router;

    private final ServerStatistics statistics;

    public Server(ClientManager clients, MessageRouter router, ServerStatistics statistics) {
        this.clients = clients;
        this.router = router;
        this.statistics = statistics;
    }

    /** A phone connected: the TCP connection and the WebSocket handshake are done. */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Message.Protocol protocol = chooseProtocol(session);
        clients.add(session, protocol);
        statistics.connectionOpened();
        log.info("Client connected: {} using {}", session.getId(), protocol.name());
    }

    /** A frame arrived from a client: turn its text into a Message. */
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage frame) {
        Client client = clients.get(session.getId());
        if (client == null) {
            return;   // the connection was closed a moment ago
        }

        statistics.frameReceived(frame.getPayloadLength());

        Message message;
        try {
            message = client.getProtocol().decode(frame.getPayload());
        } catch (Message.BadFrameException e) {
            // Only this frame is thrown away. The connection stays open for the next ones.
            statistics.badFrame();
            log.warn("Ignored a bad frame from {}: {}", session.getId(), e.getMessage());
            return;
        }
        log.info("Received {}", message);

        try {
            router.route(client, message);
        } catch (RuntimeException e) {
            // A bug while handling one message must not close the connection of everybody else.
            log.error("Could not handle {} from {}", message.getType(), session.getId(), e);
        }
    }

    /** The connection ended: the user left, the Wi-Fi dropped, the tab was closed ... */
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        if (clients.remove(session.getId()) != null) {
            statistics.connectionClosed();
        }
        log.info("Client disconnected: {} (code {})", session.getId(), status.getCode());
    }

    private Message.Protocol chooseProtocol(WebSocketSession session) {
        URI address = session.getUri();
        boolean wantsCustom = address != null && address.getPath().endsWith("/custom");
        return wantsCustom ? custom : json;
    }
}
