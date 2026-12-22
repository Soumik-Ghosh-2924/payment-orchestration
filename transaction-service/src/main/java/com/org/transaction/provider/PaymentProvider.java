package com.org.transaction.provider;

import java.math.BigDecimal;

public interface PaymentProvider {

    String getProviderName();

    ProviderResponse processPayment(
            String paymentId,
            BigDecimal amount,
            String currency
    );
}
