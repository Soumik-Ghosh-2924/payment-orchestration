package com.org.transaction.service;

import com.org.transaction.provider.PaymentProvider;
import com.org.transaction.provider.ProviderResponse;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.util.List;

@Service
public class PaymentExecutionService {

    private final List<PaymentProvider> providers;

    public PaymentExecutionService(List<PaymentProvider> providers) {
        this.providers = providers;
    }

    public ProviderResponse executePayment(
            String paymentId,
            BigDecimal amount,
            String currency
    ) {
        // Simple round-robin selection for now
        int providerIndex = Math.abs(paymentId.hashCode()) % providers.size();

        PaymentProvider selectedProvider = providers.get(providerIndex);

        return selectedProvider.processPayment(
                paymentId,
                amount,
                currency
        );
    }
}