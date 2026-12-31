
package com.org.payment.service.paymentService;

import com.org.payment.service.cacheService.IdempotencyCache;
import com.org.payment.service.cacheService.PaymentStatusPollingCache;
import com.org.payment.model.entity.Payment;
import com.org.payment.model.enums.PaymentStatus;
import com.org.payment.model.dto.cache.CachedIdempotentRecord;
import com.org.payment.model.dto.request.PaymentRequest;
import com.org.payment.exception.IdempotencyConflictException;
import com.org.payment.model.dto.response.PaymentResponse;
import com.org.payment.repository.PaymentRepository;
import com.org.payment.util.RequestHashUtil;
import lombok.RequiredArgsConstructor;
import org.apache.logging.log4j.LogManager;
import org.springframework.stereotype.Service;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.org.payment.model.dto.event.PaymentCreationEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository repository;
    private final PaymentStatusPollingCache paymentStatusPollingCache;
    private final IdempotencyCache idempotencyCache;
    private final PlatformTransactionManager transactionManager;
    private final KafkaTemplate<String, PaymentCreationEvent> kafkaTemplate;

    private final Logger logger= LogManager.getLogger(PaymentService.class);

    @Value("${payment.kafka.topic.payment-creation}")
    private String paymentCreatedTopic;

    public PaymentResponse createPayment(PaymentRequest request) {

        String idempotencyKey = request.getIdempotencyKey();
        String requestHash = RequestHashUtil.hash(RequestHashUtil.canonicalize(request));

        // 1. Check Idempotency cache
        CachedIdempotentRecord cached = idempotencyCache.get(idempotencyKey);

        if (cached != null) {
            return resolveExistingPayment(
                    cached.requestHash(),
                    requestHash,
                    cached.response()
            );
        }

        // 2. Check PostgreSQL : DB ultimate source of truth
        Optional<Payment> existing = repository.findByIdempotencyKey(idempotencyKey);

        if (existing.isPresent()) {
            return recoverExistingPayment(existing.get(), requestHash);
        }

        // 3. Attempt creation in a separate transaction
        try {
            TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);

            return transactionTemplate.execute(transactionStatus -> {

                Payment payment = new Payment();

                payment.setPaymentId(UUID.randomUUID().toString());
                payment.setIdempotencyKey(idempotencyKey);
                payment.setRequestHash(requestHash);
                payment.setAmount(request.getAmount());
                payment.setCurrency(request.getCurrency());
                payment.setUserId(request.getUserId());

                payment.initializeStatus();

                // Force INSERT now, so uniqueness violations happen here.
                repository.saveAndFlush(payment);

                payment.transitionTo(PaymentStatus.PROCESSING);
                repository.saveAndFlush(payment);

                PaymentResponse response = PaymentResponse.from(payment);

                // Run only after the transaction successfully commits.
                TransactionSynchronizationManager.registerSynchronization(
                        new TransactionSynchronization() {
                            @Override
                            public void afterCommit() {

                                // 1. Update payment status cache (best effort)
                                try {
                                    paymentStatusPollingCache.put(
                                            payment.getPaymentId(),
                                            PaymentStatus.PROCESSING
                                    );
                                } catch (RuntimeException e) {
                                    logger.warn(
                                            "Unable to update payment status cache for: {}",
                                            payment.getPaymentId(),
                                            e
                                    );
                                }

                                // 2. Update idempotency cache (best effort)
                                try {
                                    idempotencyCache.put(
                                            idempotencyKey,
                                            new CachedIdempotentRecord(
                                                    payment.getPaymentId(),
                                                    requestHash,
                                                    response
                                            )
                                    );
                                } catch (RuntimeException e) {
                                    logger.warn(
                                            "Unable to update idempotency cache for: {}",
                                            idempotencyKey,
                                            e
                                    );
                                }

                                // 3. Publish Kafka event
                                PaymentCreationEvent event = PaymentCreationEvent.from(
                                        payment.getPaymentId(),
                                        payment.getAmount().toString(),
                                        payment.getCurrency(),
                                        payment.getUserId()
                                );

                                try {
                                    kafkaTemplate.send(
                                            paymentCreatedTopic,
                                            payment.getPaymentId(),
                                            event
                                    ).whenComplete((result, exception) -> {

                                        if (exception != null) {
                                            logger.error(
                                                    "Failed to publish PaymentCreated event for paymentId: {}",
                                                    payment.getPaymentId(),
                                                    exception
                                            );
                                        } else {
                                            logger.info(
                                                    "PaymentCreated event published for paymentId: {}",
                                                    payment.getPaymentId()
                                            );
                                        }
                                    });

                                } catch (RuntimeException e) {
                                    logger.error(
                                            "Kafka publish failed synchronously for paymentId: {}",
                                            payment.getPaymentId(),
                                            e
                                    );
                                }
                            }
                        }
                );

                return response;
            });

        } catch (DataIntegrityViolationException ex) {

            // 4. A concurrent request may have inserted the same key.
            Optional<Payment> concurrentPayment = repository.findByIdempotencyKey(idempotencyKey);
            if (concurrentPayment.isEmpty()) {
                throw ex;
            }
            return recoverExistingPayment(concurrentPayment.get(), requestHash);
        }
    }

    private PaymentResponse recoverExistingPayment(Payment payment, String requestHash) {

        if (!Objects.equals(payment.getRequestHash(), requestHash)) {
            logger.warn("ALERT ! Same Idempotency Key being used.");
            throw new IdempotencyConflictException("Same idempotency key used with different payload");
        }
        PaymentResponse response = PaymentResponse.from(payment);
        idempotencyCache.put(
                payment.getIdempotencyKey(),
                new CachedIdempotentRecord(
                        payment.getPaymentId(),
                        requestHash,
                        response
                )
        );
        return response;
    }

    private PaymentResponse resolveExistingPayment(
            String cachedHash,
            String requestHash,
            PaymentResponse response) {

        if (!Objects.equals(cachedHash, requestHash)) {
            logger.warn("ALERT ! Same Idempotency Key being used.");
            throw new IdempotencyConflictException(
                    "Same idempotency key used with different payload"
            );
        }
        logger.info("Idempotency cache hit");
        return response;
    }


}
