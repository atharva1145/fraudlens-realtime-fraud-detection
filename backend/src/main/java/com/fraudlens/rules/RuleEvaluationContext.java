package com.fraudlens.rules;

import com.fraudlens.account.Account;
import com.fraudlens.account.KnownDevice;
import com.fraudlens.transaction.TransactionRecord;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public record RuleEvaluationContext(
        Account account,
        List<TransactionRecord> recentTransactions,
        List<KnownDevice> knownDevices,
        Instant transactionTimestamp,
        BigDecimal amount,
        String type,
        String deviceId,
        String ipAddress,
        String country,
        String merchantCategory,
        BigDecimal oldBalanceOrig,
        BigDecimal newBalanceOrig,
        BigDecimal oldBalanceDest,
        BigDecimal newBalanceDest,
        Double pcaAnomalyScore,
        long distinctAccountsOnDevice,
        long distinctAccountsOnIp,
        long distinctSendersToDestination
) {
    public Set<String> trustedDeviceIds() {
        if (knownDevices == null) {
            return Set.of();
        }
        return knownDevices.stream()
                .filter(KnownDevice::isTrusted)
                .map(KnownDevice::getDeviceId)
                .collect(Collectors.toSet());
    }
}
