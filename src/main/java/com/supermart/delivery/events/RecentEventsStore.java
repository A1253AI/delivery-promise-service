package com.supermart.delivery.events;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

/** Last 200 consumed events, newest first, so the demo can show what went through Kafka. */
@Component
public class RecentEventsStore {

    private static final int CAPACITY = 200;
    private final ConcurrentLinkedDeque<JsonNode> events = new ConcurrentLinkedDeque<>();

    public void add(JsonNode event) {
        events.addFirst(event);
        while (events.size() > CAPACITY) {
            events.pollLast();
        }
    }

    public List<JsonNode> recent(int limit) {
        return events.stream().limit(limit).toList();
    }
}
