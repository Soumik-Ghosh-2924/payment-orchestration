package com.org.transaction.provider.mock;

import com.org.transaction.provider.PaymentProvider;
import com.org.transaction.provider.ProviderResponse;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.util.UUID;

@Component
public class MockProviderA implements PaymentProvider {

    @Override
    public String getProviderName() {
        return "MOCK_PROVIDER_A";
    }

    @Override
    public ProviderResponse processPayment(
            String paymentId,
            BigDecimal amount,
            String currency
    ) {
        return ProviderResponse.builder()
                .providerName(getProviderName())
                .successful(true)
                .providerTransactionId(UUID.randomUUID().toString())
                .responseMessage("Payment processed successfully by Provider A")
                .build();
    }
}