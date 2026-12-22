package com.org.transaction.repository;


import com.org.transaction.dto.document.TransactionRecord;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface TransactionRepository extends MongoRepository<TransactionRecord, String> {

    Optional<TransactionRecord> findByPaymentId(String paymentId);
}
