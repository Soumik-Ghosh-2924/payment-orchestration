package com.org.payment.model.dto.event;

import java.time.Instant;

public record PaymentProcessedEvent(
        String eventId,
        String paymentId,
        String status,
        String providerName,
        String providerTransactionId,
        String responseMessage,
        Instant occurredAt
) {}
