package com.fraudlens.alert;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FraudAlertRepository extends JpaRepository<FraudAlert, Long> {
    Optional<FraudAlert> findByAlertId(String alertId);
    Optional<FraudAlert> findByTransactionId(String transactionId);
    List<FraudAlert> findTop100ByOrderByCreatedAtDesc();
    List<FraudAlert> findByStatusOrderByCreatedAtDesc(AlertStatus status);
    long countByStatus(AlertStatus status);
    long countByStatusIn(List<AlertStatus> statuses);
}
