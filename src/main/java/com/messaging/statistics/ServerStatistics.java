package com.messaging.statistics;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Real-time server metrics for monitoring and debugging.
 *
 * - Counters are updated by the WebSocket code (thread-safe: LongAdder / AtomicLong).
 * - Every second {@link #tick()} turns the counters into per-second rates.
 * - Every 10 seconds a one-line summary is written to the server log.
 * - GET http://&lt;laptop-ip&gt;:8080/stats returns everything as JSON.
 *
 * Traffic is also counted per protocol ("json" / "custom") for the protocol comparison.
 */
@RestController
public class ServerStatistics {

    private static final Logger log = LoggerFactory.getLogger(ServerStatistics.class);

    private final Instant startedAt = Instant.now();

    private final AtomicLong activeConnections = new AtomicLong();
    private final LongAdder totalConnections = new LongAdder();
    private final LongAdder closedConnections = new LongAdder();
    private final LongAdder framesIn = new LongAdder();
    private final LongAdder framesOut = new LongAdder();
    private final LongAdder bytesIn = new LongAdder();
    private final LongAdder bytesOut = new LongAdder();
    private final LongAdder messagesStored = new LongAdder();
    private final LongAdder messagesDelivered = new LongAdder();   // forwarded live to an online receiver
    private final LongAdder duplicatesDropped = new LongAdder();
    private final LongAdder protocolErrors = new LongAdder();

    /** protocol name -> [frames, bytes] counters, both directions. */
    private final Map<String, ProtocolTraffic> perProtocol = new ConcurrentHashMap<>();

    // values of the last second, written by tick()
    private volatile double framesInPerSec, framesOutPerSec, bytesInPerSec, bytesOutPerSec;
    private long lastFramesIn, lastFramesOut, lastBytesIn, lastBytesOut;
    private int ticks;

    private static class ProtocolTraffic {
        final LongAdder frames = new LongAdder();
        final LongAdder bytes = new LongAdder();
        final AtomicLong connections = new AtomicLong();
    }

    private ProtocolTraffic traffic(String protocol) {
        return perProtocol.computeIfAbsent(protocol, p -> new ProtocolTraffic());
    }

    // ---------- called by the server code ----------

    public void connectionOpened(String protocol) {
        activeConnections.incrementAndGet();
        totalConnections.increment();
        traffic(protocol).connections.incrementAndGet();
    }

    public void connectionClosed(String protocol) {
        activeConnections.decrementAndGet();
        closedConnections.increment();
        traffic(protocol).connections.decrementAndGet();
    }

    public void frameIn(String protocol, int bytes) {
        framesIn.increment();
        bytesIn.add(bytes);
        traffic(protocol).frames.increment();
        traffic(protocol).bytes.add(bytes);
    }

    public void frameOut(String protocol, int bytes) {
        framesOut.increment();
        bytesOut.add(bytes);
        traffic(protocol).frames.increment();
        traffic(protocol).bytes.add(bytes);
    }

    public void messageStored()    { messagesStored.increment(); }
    public void messageDelivered() { messagesDelivered.increment(); }
    public void duplicateDropped() { duplicatesDropped.increment(); }
    public void protocolError()    { protocolErrors.increment(); }

    public long activeConnections() { return activeConnections.get(); }

    // ---------- rates ----------

    /** Runs every second: rate = counter now - counter one second ago. */
    @Scheduled(fixedRate = 1000)
    public void tick() {
        long fi = framesIn.sum(), fo = framesOut.sum(), bi = bytesIn.sum(), bo = bytesOut.sum();
        framesInPerSec = fi - lastFramesIn;
        framesOutPerSec = fo - lastFramesOut;
        bytesInPerSec = bi - lastBytesIn;
        bytesOutPerSec = bo - lastBytesOut;
        lastFramesIn = fi; lastFramesOut = fo; lastBytesIn = bi; lastBytesOut = bo;

        if (++ticks % 10 == 0) {
            log.info("[stats] active={} total={} in={} fr/s ({} B/s) out={} fr/s ({} B/s) stored={} dup={} errors={}",
                    activeConnections.get(), totalConnections.sum(),
                    framesInPerSec, bytesInPerSec, framesOutPerSec, bytesOutPerSec,
                    messagesStored.sum(), duplicatesDropped.sum(), protocolErrors.sum());
        }
    }

    // ---------- HTTP endpoint ----------

    /** Snapshot of all metrics, e.g. open http://localhost:8080/stats in a browser. */
    @GetMapping("/stats")
    public Map<String, Object> snapshot() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("uptimeSeconds", Duration.between(startedAt, Instant.now()).toSeconds());
        s.put("activeConnections", activeConnections.get());
        s.put("totalConnections", totalConnections.sum());
        s.put("closedConnections", closedConnections.sum());
        s.put("framesIn", framesIn.sum());
        s.put("framesOut", framesOut.sum());
        s.put("bytesIn", bytesIn.sum());
        s.put("bytesOut", bytesOut.sum());
        s.put("framesInPerSec", framesInPerSec);
        s.put("framesOutPerSec", framesOutPerSec);
        s.put("bytesInPerSec", bytesInPerSec);
        s.put("bytesOutPerSec", bytesOutPerSec);
        s.put("messagesStored", messagesStored.sum());
        s.put("messagesDeliveredLive", messagesDelivered.sum());
        s.put("duplicatesDropped", duplicatesDropped.sum());
        s.put("protocolErrors", protocolErrors.sum());

        Map<String, Object> protocols = new TreeMap<>();
        perProtocol.forEach((name, t) -> {
            long frames = t.frames.sum(), bytes = t.bytes.sum();
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("activeConnections", t.connections.get());
            p.put("frames", frames);
            p.put("bytes", bytes);
            p.put("avgFrameBytes", frames == 0 ? 0 : Math.round(bytes * 10.0 / frames) / 10.0);
            protocols.put(name, p);
        });
        s.put("perProtocol", protocols);
        return s;
    }
}
