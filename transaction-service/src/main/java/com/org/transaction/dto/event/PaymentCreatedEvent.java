package com.org.transaction.dto.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PaymentCreatedEvent(
        String eventId,
        String paymentId,
        String amount,
        String currency,
        String userId,
        Instant occurredAt
) {}
