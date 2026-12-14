package com.messaging.statistics;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Counts what the server does and shows the numbers at http://localhost:8080/stats.
 * Many threads add to the counters at the same time, so they are AtomicLongs.
 */
@RestController
public class ServerStatistics {

    private final AtomicLong totalConnections = new AtomicLong();
    private final AtomicLong activeConnections = new AtomicLong();
    private final AtomicLong framesIn = new AtomicLong();
    private final AtomicLong framesOut = new AtomicLong();
    private final AtomicLong bytesIn = new AtomicLong();
    private final AtomicLong bytesOut = new AtomicLong();
    private final AtomicLong badFrames = new AtomicLong();
    private final AtomicLong messagesStored = new AtomicLong();
    private final AtomicLong duplicatesIgnored = new AtomicLong();

    public void connectionOpened() {
        totalConnections.incrementAndGet();
        activeConnections.incrementAndGet();
    }

    public void connectionClosed() {
        activeConnections.decrementAndGet();
    }

    public void frameReceived(int bytes) {
        framesIn.incrementAndGet();
        bytesIn.addAndGet(bytes);
    }

    public void frameSent(int bytes) {
        framesOut.incrementAndGet();
        bytesOut.addAndGet(bytes);
    }

    public void badFrame() {
        badFrames.incrementAndGet();
    }

    public void messageStored() {
        messagesStored.incrementAndGet();
    }

    public void duplicateIgnored() {
        duplicatesIgnored.incrementAndGet();
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, Object> numbers = new LinkedHashMap<>();
        numbers.put("activeConnections", activeConnections.get());
        numbers.put("totalConnections", totalConnections.get());
        numbers.put("framesIn", framesIn.get());
        numbers.put("framesOut", framesOut.get());
        numbers.put("bytesIn", bytesIn.get());
        numbers.put("bytesOut", bytesOut.get());
        numbers.put("badFrames", badFrames.get());
        numbers.put("messagesStored", messagesStored.get());
        numbers.put("duplicatesIgnored", duplicatesIgnored.get());
        return numbers;
    }
}
