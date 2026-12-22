package com.org.transaction.provider;

import lombok.Builder;

@Builder
public record ProviderResponse(
        String providerName,
        boolean successful,
        String providerTransactionId,
        String responseMessage
) {}
