package com.org.payment.kafka;

import com.org.payment.model.dto.event.PaymentProcessedEvent;
import com.org.payment.model.dto.response.PaymentResponse;
import com.org.payment.model.entity.Payment;
import com.org.payment.model.enums.PaymentStatus;
import com.org.payment.repository.PaymentRepository;
import com.org.payment.service.cacheService.IdempotencyCache;
import com.org.payment.service.cacheService.PaymentStatusPollingCache;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentProcessedConsumer {

    private final PaymentRepository paymentRepository;
    private final PaymentStatusPollingCache paymentStatusPollingCache;
    private final IdempotencyCache idempotencyCache;

    @Value("${payment.kafka.topic.payment-processed}")
    private String paymentProcessedTopic;

    @KafkaListener(
            topics = "${payment.kafka.topic.payment-processed}",
            groupId = "${spring.kafka.consumer.group-id}"
    )
    @Transactional
    public void consume(PaymentProcessedEvent event) {

        Payment payment = paymentRepository.findByPaymentId(event.paymentId());

        if (payment == null) {
            throw new IllegalStateException(
                    "Payment not found: " + event.paymentId()
            );
        }

        PaymentStatus nextStatus = PaymentStatus.valueOf(event.status());

        if (nextStatus != PaymentStatus.SUCCESS &&
                nextStatus != PaymentStatus.FAILED) {
            throw new IllegalArgumentException(
                    "Invalid terminal payment status: " + event.status()
            );
        }

        // Duplicate delivery or already-terminal payment.
        if (payment.getStatus().isTerminal()) {

            if (payment.getStatus() != nextStatus) {
                log.error(
                        "Conflicting terminal event | paymentId={} | existing={} | incoming={}",
                        event.paymentId(), payment.getStatus(), nextStatus
                );
            }

            refreshCachesAfterCommit(payment);
            return;
        }

        payment.transitionTo(nextStatus);
        paymentRepository.save(payment);

        refreshCachesAfterCommit(payment);

        log.info(
                "Payment status updated | paymentId={} | status={} | provider={}",
                event.paymentId(),
                nextStatus,
                event.providerName()
        );
    }

    private void refreshCachesAfterCommit(Payment payment) {

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {

                        paymentStatusPollingCache.put(
                                payment.getPaymentId(),
                                payment.getStatus()
                        );

                        idempotencyCache.put(
                                payment.getIdempotencyKey(),
                                new com.org.payment.model.dto.cache.CachedIdempotentRecord(
                                        payment.getPaymentId(),
                                        payment.getRequestHash(),
                                        PaymentResponse.from(payment)
                                )
                        );
                    }
                }
        );
    }
}
