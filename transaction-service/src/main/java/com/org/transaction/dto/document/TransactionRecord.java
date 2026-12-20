package com.org.transaction.dto.document;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "transactions")
public class TransactionRecord {

    @Id
    private String id;

    private String eventId;

    @Indexed(unique = true)
    private String paymentId;

    private String amount;
    private String currency;
    private String userId;
    private String status;
    private Instant createdAt;

    private String providerName;
    private String providerTransactionId;
    private String responseMessage;
}