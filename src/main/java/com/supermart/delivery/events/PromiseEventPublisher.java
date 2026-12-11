package com.supermart.delivery.events;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supermart.delivery.domain.DeliveryPromise;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;

/** Fire-and-forget: a failed publish is logged and never fails the shopper's request. */
@Component
public class PromiseEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(PromiseEventPublisher.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final String topic;

    public PromiseEventPublisher(KafkaTemplate<String, String> kafka, ObjectMapper mapper, Clock clock,
                                 @Value("${delivery.kafka.topic}") String topic) {
        this.kafka = kafka;
        this.mapper = mapper;
        this.clock = clock;
        this.topic = topic;
    }

    public void publishShown(DeliveryPromise promise, ImpressionContext ctx) {
        DeliveryPromiseShownEvent event = DeliveryPromiseShownEvent.of(promise, ctx, clock.instant());
        String json;
        try {
            json = mapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            log.error("Cannot serialize event {}", event.eventId(), e);
            return;
        }
        try {
            kafka.send(topic, event.itemId(), json).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.warn("Publish failed for event {}: {}", event.eventId(), ex.toString());
                } else {
                    log.debug("Published {} to {}-{}@{}", event.eventId(), topic,
                            result.getRecordMetadata().partition(), result.getRecordMetadata().offset());
                }
            });
        } catch (RuntimeException e) {
            log.warn("Publish failed for event {}: {}", event.eventId(), e.toString());
        }
    }
}
