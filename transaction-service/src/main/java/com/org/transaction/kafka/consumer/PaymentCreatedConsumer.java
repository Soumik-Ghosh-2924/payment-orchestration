
package com.org.transaction.kafka.consumer;

import com.org.transaction.dto.document.TransactionRecord;
import com.org.transaction.dto.event.PaymentCreatedEvent;
import com.org.transaction.dto.event.PaymentProcessedEvent;
import com.org.transaction.kafka.producer.PaymentProcessedProducer;
import com.org.transaction.provider.ProviderResponse;
import com.org.transaction.repository.TransactionRepository;

import com.org.transaction.service.PaymentExecutionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentCreatedConsumer {

    private final TransactionRepository transactionRepository;
    private final PaymentExecutionService paymentExecutionService;
    private final PaymentProcessedProducer paymentProcessedProducer;

    @KafkaListener(topics = "${payment.kafka.topic.payment-creation}",
            groupId = "${spring.kafka.consumer.group-id}")
    public void consume(PaymentCreatedEvent event) {

        TransactionRecord record = TransactionRecord.builder()
                .eventId(event.eventId())
                .paymentId(event.paymentId())
                .amount(event.amount())
                .currency(event.currency())
                .userId(event.userId())
                .status("INITIATED")
                .createdAt(Instant.now())
                .build();

        try {
            ProviderResponse response = paymentExecutionService.executePayment(
                    event.paymentId(),
                    new BigDecimal(event.amount()),
                    event.currency()
            );

            record.setProviderName(response.providerName());
            record.setProviderTransactionId(response.providerTransactionId());
            record.setResponseMessage(response.responseMessage());
            record.setStatus(response.successful() ? "SUCCESS" : "FAILED");

        } catch (Exception exception) {
            record.setStatus("FAILED");
            record.setResponseMessage(exception.getMessage());
        }

        transactionRepository.save(record);

        log.info(
                "Payment execution completed & persisted in transaction document | paymentId={} | status={} | provider={}",
                event.paymentId(),
                record.getStatus(),
                record.getProviderName()
        );

        PaymentProcessedEvent processedEvent= new PaymentProcessedEvent(
                UUID.randomUUID().toString(),
                event.paymentId(),
                record.getStatus(),
                record.getProviderName(),
                record.getProviderTransactionId(),
                record.getResponseMessage(),
                Instant.now()
        );

        paymentProcessedProducer.publish(processedEvent);
    }
}
