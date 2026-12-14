package com.fraudlens.transaction;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransactionRepository extends JpaRepository<TransactionRecord, Long> {
    Optional<TransactionRecord> findByTransactionId(String transactionId);
    Optional<TransactionRecord> findByIdempotencyKey(String idempotencyKey);
    boolean existsByTransactionId(String transactionId);

    List<TransactionRecord> findTop100ByOrderByTimestampDesc();
    List<TransactionRecord> findTop100ByFlaggedTrueOrderByTimestampDesc();
    List<TransactionRecord> findTop50BySourceAccountOrderByTimestampDesc(String sourceAccount);
    List<TransactionRecord> findTop200ByOrderByTimestampAsc();

    List<TransactionRecord> findBySourceAccountAndTimestampBetweenOrderByTimestampDesc(
            String sourceAccount, Instant start, Instant end);

    @Query("SELECT COUNT(DISTINCT t.sourceAccount) FROM TransactionRecord t "
            + "WHERE t.deviceId = :deviceId AND t.timestamp >= :since AND t.sourceAccount <> :excludeAccount")
    long countOtherAccountsUsingDevice(
            @Param("deviceId") String deviceId,
            @Param("since") Instant since,
            @Param("excludeAccount") String excludeAccount);

    @Query("SELECT COUNT(DISTINCT t.sourceAccount) FROM TransactionRecord t "
            + "WHERE t.ipAddress = :ipAddress AND t.timestamp >= :since AND t.sourceAccount <> :excludeAccount")
    long countOtherAccountsUsingIp(
            @Param("ipAddress") String ipAddress,
            @Param("since") Instant since,
            @Param("excludeAccount") String excludeAccount);

    @Query("SELECT COUNT(DISTINCT t.sourceAccount) FROM TransactionRecord t "
            + "WHERE t.destinationAccount = :destAccount AND t.timestamp >= :since AND t.sourceAccount <> :excludeAccount")
    long countOtherSendersToDestination(
            @Param("destAccount") String destAccount,
            @Param("since") Instant since,
            @Param("excludeAccount") String excludeAccount);

    long countByFlaggedTrue();

    @Query("SELECT COALESCE(AVG(t.processingTimeMs), 0) FROM TransactionRecord t")
    double averageProcessingTimeMs();

    @Query("SELECT COALESCE(AVG(t.riskScore), 0) FROM TransactionRecord t")
    double averageRiskScore();

    @Query("SELECT COUNT(t) FROM TransactionRecord t WHERE t.riskLevel = :level")
    long countByRiskLevel(@Param("level") RiskLevel level);
}
