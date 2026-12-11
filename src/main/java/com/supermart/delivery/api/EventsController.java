package com.supermart.delivery.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.supermart.delivery.events.RecentEventsStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Demo helper: shows events the sample consumer has read back from Kafka. */
@RestController
public class EventsController {

    private final RecentEventsStore store;

    public EventsController(RecentEventsStore store) {
        this.store = store;
    }

    @GetMapping("/v1/events/recent")
    public List<JsonNode> recent(@RequestParam(defaultValue = "20") int limit) {
        return store.recent(Math.max(1, Math.min(limit, 200)));
    }
}
