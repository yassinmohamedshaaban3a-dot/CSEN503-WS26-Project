package com.messaging;

import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.messaging.messaging.ClientManager;
import com.messaging.messaging.MessageRouter;
import com.messaging.protocol.CustomProtocol;
import com.messaging.protocol.JsonProtocol;
import com.messaging.protocol.Message;
import com.messaging.statistics.ServerStatistics;

/**
 * The WebSocket server: receives the transport-layer events of every socket.
 *
 * WebSocket runs over one TCP connection per client. Spring (embedded Tomcat) accepts the
 * connections and calls these methods, each socket possibly on a different thread:
 *   afterConnectionEstablished -> a phone connected (TCP + WebSocket handshake done)
 *   handleTextMessage          -> one frame arrived: decode with the socket's protocol, route it
 *   afterConnectionClosed      -> the socket closed (logout, Wi-Fi lost, tab closed, ...)
 *
 * The protocol is chosen by the URL the client opened: /ws = JSON, /ws/custom = CSP/1.
 * Nothing that happens on one socket (bad frame, exception, close) disturbs the others.
 */
@Component
public class Server extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(Server.class);

    private final Message.Codec json = new JsonProtocol();
    private final Message.Codec custom = new CustomProtocol();

    private final ClientManager clients;
    private final MessageRouter router;
    private final ServerStatistics stats;

    public Server(ClientManager clients, MessageRouter router, ServerStatistics stats) {
        this.clients = clients;
        this.router = router;
        this.stats = stats;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String path = session.getUri() == null ? "" : session.getUri().getPath();
        Message.Codec codec = path.endsWith("/custom") ? custom : json;
        ClientManager.Client c = clients.add(session, codec);
        stats.connectionOpened(codec.name());
        log.info("connected {} from {} using {} (active: {})",
                c.id(), c.remoteAddress(), codec.name(), stats.activeConnections());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage frame) {
        ClientManager.Client c = clients.get(session.getId());
        if (c == null) return;                         // already closed
        String text = frame.getPayload();
        stats.frameIn(c.codec().name(), text.getBytes(StandardCharsets.UTF_8).length);

        Message m;
        try {
            m = c.codec().decode(text);
        } catch (Message.ProtocolException e) {
            // Bad encapsulation: drop this frame only, keep the connection open.
            stats.protocolError();
            log.warn("bad {} frame from {}: {}", c.codec().name(), c.id(), e.getMessage());
            return;
        }
        try {
            router.route(c, m);
        } catch (RuntimeException e) {
            // A bug while handling one message must not close this socket or affect others.
            log.error("error handling {} from {}", m, c.user(), e);
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable error) {
        // e.g. the phone lost Wi-Fi. afterConnectionClosed() is called next and cleans up.
        log.debug("transport error on {}: {}", session.getId(), error.getMessage());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        ClientManager.Client c = clients.remove(session.getId());
        if (c == null) return;
        stats.connectionClosed(c.codec().name());
        log.info("disconnected {} ({}) code {} (active: {})",
                c.user() == null ? c.id() : c.user(), c.codec().name(), status.getCode(), stats.activeConnections());
    }
}
