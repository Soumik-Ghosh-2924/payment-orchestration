package com.org.transaction.kafka.producer;

import com.org.transaction.dto.event.PaymentProcessedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PaymentProcessedProducer {

    private final KafkaTemplate<String, PaymentProcessedEvent> kafkaTemplate;

    @Value("${payment.kafka.topic.payment-processed}")
    private String topic;

    public void publish(PaymentProcessedEvent event) {
        System.out.println("Publishing event back to producer post processing via Payment-Providers.");
        kafkaTemplate.send(topic, event.paymentId(), event);
    }
}