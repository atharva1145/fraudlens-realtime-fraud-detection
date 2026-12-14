package com.fraudlens.cases;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FraudCaseRepository extends JpaRepository<FraudCase, Long> {
    Optional<FraudCase> findByCaseId(String caseId);
    Optional<FraudCase> findByTransactionId(String transactionId);
    List<FraudCase> findTop100ByOrderByUpdatedAtDesc();
    List<FraudCase> findByStatusOrderByUpdatedAtDesc(CaseStatus status);
    List<FraudCase> findByAccountNumberOrderByUpdatedAtDesc(String accountNumber);
    long countByStatusIn(List<CaseStatus> statuses);
}
