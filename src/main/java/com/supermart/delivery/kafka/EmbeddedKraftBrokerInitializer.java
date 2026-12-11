package com.supermart.delivery.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.DefaultSingletonBeanRegistry;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.kafka.test.EmbeddedKafkaKraftBroker;

import java.util.Map;

/**
 * Starts a single-node KRaft Kafka broker (no ZooKeeper) inside the app before any Kafka bean is created,
 * then points spring.kafka.bootstrap-servers at it. Dev/prototype only: set
 * delivery.kafka.embedded.enabled=false and spring.kafka.bootstrap-servers to use a real cluster.
 * Registered in META-INF/spring.factories so it also runs for @SpringBootTest.
 */
public class EmbeddedKraftBrokerInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final Logger log = LoggerFactory.getLogger(EmbeddedKraftBrokerInitializer.class);

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        ConfigurableEnvironment env = context.getEnvironment();
        if (!env.getProperty("delivery.kafka.embedded.enabled", Boolean.class, false)) {
            return;
        }
        int port = env.getProperty("delivery.kafka.embedded.port", Integer.class, 9092);
        int partitions = env.getProperty("delivery.kafka.partitions", Integer.class, 3);
        String topic = env.getRequiredProperty("delivery.kafka.topic");

        EmbeddedKafkaKraftBroker broker = new EmbeddedKafkaKraftBroker(1, partitions, topic);
        if (port > 0) {
            broker.kafkaPorts(port);
        }
        broker.afterPropertiesSet();
        String servers = broker.getBrokersAsString();

        env.getPropertySources().addFirst(new MapPropertySource("embeddedKraftBroker",
                Map.of("spring.kafka.bootstrap-servers", servers)));

        // Registered first, so it is destroyed last: after listeners and producers have shut down.
        ConfigurableListableBeanFactory beanFactory = context.getBeanFactory();
        beanFactory.registerSingleton("embeddedKraftBroker", broker);
        if (beanFactory instanceof DefaultSingletonBeanRegistry registry) {
            registry.registerDisposableBean("embeddedKraftBroker", broker);
        }
        log.info("Embedded KRaft Kafka broker started at {} with topic '{}' ({} partitions)", servers, topic, partitions);
    }
}
