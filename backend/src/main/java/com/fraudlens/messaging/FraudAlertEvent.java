package com.fraudlens.messaging;

import java.time.Instant;

public record FraudAlertEvent(
        String alertId,
        String transactionId,
        String accountNumber,
        int riskScore,
        String severity,
        String title,
        String summary,
        Instant createdAt
) {
}
