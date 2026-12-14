package com.fraudlens.messaging;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionScoredEvent(
        String transactionId,
        String sourceAccount,
        String destinationAccount,
        BigDecimal amount,
        String currency,
        int riskScore,
        String riskLevel,
        String verdict,
        boolean flagged,
        Instant timestamp
) {
}
