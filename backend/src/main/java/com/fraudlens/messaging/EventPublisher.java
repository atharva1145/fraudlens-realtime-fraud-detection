package com.fraudlens.messaging;

public interface EventPublisher {
    void publishTransactionIngested(String transactionId, String sourceAccount, String payloadSummary);
    void publishTransactionScored(TransactionScoredEvent event);
    void publishAlertCreated(FraudAlertEvent event);
    String transportMode();
}
