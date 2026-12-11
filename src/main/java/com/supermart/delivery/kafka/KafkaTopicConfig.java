package com.supermart.delivery.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    /** Created if missing when pointing at a real broker; the embedded broker already has it. */
    @Bean
    NewTopic deliveryPromiseShownTopic(@Value("${delivery.kafka.topic}") String topic,
                                       @Value("${delivery.kafka.partitions:3}") int partitions) {
        return TopicBuilder.name(topic).partitions(partitions).replicas(1).build();
    }
}
