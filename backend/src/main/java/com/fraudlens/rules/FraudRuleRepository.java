package com.fraudlens.rules;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FraudRuleRepository extends JpaRepository<FraudRule, Long> {
    Optional<FraudRule> findByRuleCode(String ruleCode);
    boolean existsByRuleCode(String ruleCode);
    List<FraudRule> findByEnabledTrueOrderByWeightPointsDesc();
    List<FraudRule> findAllByOrderByWeightPointsDesc();
}
