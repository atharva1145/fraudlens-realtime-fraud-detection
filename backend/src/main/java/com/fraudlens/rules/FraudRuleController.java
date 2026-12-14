package com.fraudlens.rules;

import com.fraudlens.alert.AlertSeverity;
import com.fraudlens.cases.AuditService;
import com.fraudlens.config.GlobalExceptionHandler.DuplicateResourceException;
import com.fraudlens.config.GlobalExceptionHandler.ResourceNotFoundException;
import com.fraudlens.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/rules")
public class FraudRuleController {

    private final FraudRuleRepository ruleRepository;
    private final AuditService auditService;

    public FraudRuleController(FraudRuleRepository ruleRepository, AuditService auditService) {
        this.ruleRepository = ruleRepository;
        this.auditService = auditService;
    }

    @GetMapping
    public List<FraudRule> listRules() {
        return ruleRepository.findAllByOrderByWeightPointsDesc();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FraudRule createRule(@Valid @RequestBody RuleRequest req) {
        if (ruleRepository.existsByRuleCode(req.ruleCode().trim().toUpperCase())) {
            throw new DuplicateResourceException("Rule code already exists: " + req.ruleCode());
        }
        FraudRule rule = new FraudRule();
        applyRequest(rule, req);
        FraudRule saved = ruleRepository.save(rule);
        auditService.record("RULE", saved.getRuleCode(), "RULE_CREATED", SecurityUtils.currentActor("ADMIN"), null,
                "enabled=" + saved.isEnabled() + ",shadow=" + saved.isShadowMode() + ",weight=" + saved.getWeightPoints(),
                saved.getName());
        return saved;
    }

    @PutMapping("/{id}")
    public FraudRule updateRule(@PathVariable Long id, @Valid @RequestBody RuleRequest req) {
        FraudRule rule = ruleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rule not found: " + id));
        String prev = "enabled=" + rule.isEnabled() + ",shadow=" + rule.isShadowMode() + ",threshold=" + rule.getThresholdValue();
        applyRequest(rule, req);
        FraudRule saved = ruleRepository.save(rule);
        String next = "enabled=" + saved.isEnabled() + ",shadow=" + saved.isShadowMode() + ",threshold=" + saved.getThresholdValue();
        auditService.record("RULE", saved.getRuleCode(), "RULE_UPDATED", SecurityUtils.currentActor("ADMIN"), prev, next, saved.getName());
        return saved;
    }

    @PatchMapping("/{id}/toggle")
    public FraudRule toggleRule(@PathVariable Long id) {
        FraudRule rule = ruleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rule not found: " + id));
        boolean prev = rule.isEnabled();
        rule.setEnabled(!prev);
        FraudRule saved = ruleRepository.save(rule);
        auditService.record("RULE", saved.getRuleCode(), "RULE_TOGGLED", SecurityUtils.currentActor("ADMIN"),
                String.valueOf(prev), String.valueOf(saved.isEnabled()), saved.getName());
        return saved;
    }

    @PatchMapping("/{id}/shadow")
    public FraudRule toggleShadowMode(@PathVariable Long id) {
        FraudRule rule = ruleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rule not found: " + id));
        boolean prev = rule.isShadowMode();
        rule.setShadowMode(!prev);
        FraudRule saved = ruleRepository.save(rule);
        auditService.record("RULE", saved.getRuleCode(), "RULE_SHADOW_TOGGLED", SecurityUtils.currentActor("ADMIN"),
                "shadow=" + prev, "shadow=" + saved.isShadowMode(), saved.getName());
        return saved;
    }

    private void applyRequest(FraudRule rule, RuleRequest req) {
        rule.setRuleCode(req.ruleCode().trim().toUpperCase());
        rule.setName(req.name());
        rule.setDescription(req.description());
        rule.setCategory(req.category());
        rule.setOperator(req.operator());
        rule.setThresholdValue(req.thresholdValue());
        rule.setWindowMinutes(req.windowMinutes() != null ? req.windowMinutes() : 5);
        rule.setWeightPoints(req.weightPoints());
        rule.setEnabled(req.enabled() == null || req.enabled());
        rule.setShadowMode(Boolean.TRUE.equals(req.shadowMode()));
        rule.setSeverity(req.severity() != null ? req.severity() : AlertSeverity.HIGH);
    }

    public record RuleRequest(
            @NotBlank String ruleCode,
            @NotBlank String name,
            String description,
            @NotNull RuleCategory category,
            @NotNull RuleOperator operator,
            double thresholdValue,
            @Min(1) Integer windowMinutes,
            @Min(1) @Max(100) int weightPoints,
            Boolean enabled,
            Boolean shadowMode,
            AlertSeverity severity
    ) {
    }
}
