package com.fraudlens.transaction;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;

public record TransactionIngestionRequest(
        String transactionId,
        String idempotencyKey,
        @NotBlank(message = "sourceAccount is required")
        String sourceAccount,
        @NotBlank(message = "destinationAccount is required")
        String destinationAccount,
        @NotNull(message = "type is required")
        TransactionType type,
        Channel channel,
        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", message = "amount must be positive")
        BigDecimal amount,
        @NotBlank(message = "currency is required")
        @Size(min = 3, max = 3, message = "currency must be a 3-letter ISO code")
        String currency,
        BigDecimal oldBalanceOrig,
        BigDecimal newBalanceOrig,
        BigDecimal oldBalanceDest,
        BigDecimal newBalanceDest,
        String deviceId,
        String ipAddress,
        @Size(min = 2, max = 3)
        String country,
        String city,
        String merchantCategory,
        String merchantName,
        String datasetSource,
        Double pcaAnomalyScore,
        Instant timestamp,
        Boolean groundTruthFraud,
        Boolean autoProvisionAccounts
) {
}
