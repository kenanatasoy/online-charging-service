package com.kenanatasoy.charging.adapter.out.messaging;

import com.kenanatasoy.charging.application.port.out.UsageEventPublisher;
import com.kenanatasoy.charging.domain.model.UsageEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** Publishes usage events keyed by account, so all events of one subscriber land on the same partition in order. */
@Component
class KafkaUsageEventPublisher implements UsageEventPublisher {

    private final KafkaTemplate<String, UsageEvent> kafka;
    private final String topic;

    KafkaUsageEventPublisher(KafkaTemplate<String, UsageEvent> kafka,
                             @Value("${charging.topics.usage-events}") String topic) {
        this.kafka = kafka;
        this.topic = topic;
    }

    @Override
    public void publish(UsageEvent event) {
        kafka.send(topic, event.accountId(), event);
    }
}
