package com.supermart.delivery.events;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Sample downstream consumer (stands in for analytics / promise-accuracy tracking). */
@Component
public class PromiseEventListener {

    private static final Logger log = LoggerFactory.getLogger(PromiseEventListener.class);

    private final ObjectMapper mapper;
    private final RecentEventsStore store;

    public PromiseEventListener(ObjectMapper mapper, RecentEventsStore store) {
        this.mapper = mapper;
        this.store = store;
    }

    @KafkaListener(topics = "${delivery.kafka.topic}", groupId = "promise-analytics")
    public void onPromiseShown(ConsumerRecord<String, String> record) throws Exception {
        JsonNode event = mapper.readTree(record.value());
        store.add(event);
        log.info("Consumed delivery-promise-shown p{}@{} item={} zip={} source={} options={}",
                record.partition(), record.offset(), event.path("itemId").asText(),
                event.path("customerZip").asText(), event.path("source").asText(), event.path("options").size());
    }
}
