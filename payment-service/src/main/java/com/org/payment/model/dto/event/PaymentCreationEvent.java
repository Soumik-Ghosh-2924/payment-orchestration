package com.org.payment.model.dto.event;

import java.time.Instant;
import java.util.UUID;

public record PaymentCreationEvent(
        String eventId,
        String paymentId,
        String amount,
        String currency,
        String userId,
        Instant occurredAt) {
    public static PaymentCreationEvent from(
            String paymentId,
            String amount,
            String currency,
            String userId
    ) {
        return new PaymentCreationEvent(
                UUID.randomUUID().toString(),
                paymentId,
                amount,
                currency,
                userId,
                Instant.now()
        );
    }
}
