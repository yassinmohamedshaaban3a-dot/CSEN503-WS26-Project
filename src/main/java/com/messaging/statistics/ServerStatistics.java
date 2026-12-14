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

    public void connectionOpened() {
        totalConnections.incrementAndGet();
        activeConnections.incrementAndGet();
    }

    public void connectionClosed() {
        activeConnections.decrementAndGet();
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, Object> numbers = new LinkedHashMap<>();
        numbers.put("activeConnections", activeConnections.get());
        numbers.put("totalConnections", totalConnections.get());
        return numbers;
    }
}
