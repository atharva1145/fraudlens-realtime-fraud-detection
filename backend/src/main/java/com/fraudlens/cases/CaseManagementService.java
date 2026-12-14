package com.fraudlens.cases;

import com.fraudlens.account.AccountStatus;
import com.fraudlens.account.AccountService;
import com.fraudlens.account.AccountDtos.UpdateAccountStatusRequest;
import com.fraudlens.alert.AlertService;
import com.fraudlens.alert.AlertStatus;
import com.fraudlens.alert.FraudAlert;
import com.fraudlens.config.GlobalExceptionHandler.ResourceNotFoundException;
import com.fraudlens.security.SecurityUtils;
import com.fraudlens.transaction.TransactionRecord;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CaseManagementService {

    private final FraudCaseRepository caseRepository;
    private final AuditService auditService;
    private final AccountService accountService;
    private final AlertService alertService;

    public CaseManagementService(
            FraudCaseRepository caseRepository,
            AuditService auditService,
            AccountService accountService,
            AlertService alertService) {
        this.caseRepository = caseRepository;
        this.auditService = auditService;
        this.accountService = accountService;
        this.alertService = alertService;
    }

    @Transactional
    public FraudCase openCaseForAlert(TransactionRecord tx, FraudAlert alert) {
        return caseRepository.findByTransactionId(tx.getTransactionId()).orElseGet(() -> {
            FraudCase fraudCase = new FraudCase();
            fraudCase.setCaseId("CASE-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            fraudCase.setAlertId(alert != null ? alert.getAlertId() : null);
            fraudCase.setTransactionId(tx.getTransactionId());
            fraudCase.setAccountNumber(tx.getSourceAccount());
            fraudCase.setRiskScore(tx.getRiskScore());
            fraudCase.setPriority(tx.getRiskScore() >= 82 ? CasePriority.URGENT : CasePriority.HIGH);
            fraudCase.setStatus(CaseStatus.OPEN);
            fraudCase.setAssignedTo("fraud-triage-queue");
            fraudCase.setTitle("Investigate " + tx.getType() + " $" + tx.getAmount() + " [" + tx.getRiskLevel() + "]");
            FraudCase saved = caseRepository.save(fraudCase);
            auditService.record(
                    "CASE",
                    saved.getCaseId(),
                    "CASE_OPENED",
                    "SYSTEM",
                    null,
                    saved.getStatus().name(),
                    "Auto-opened from risk score " + tx.getRiskScore() + " on tx " + tx.getTransactionId());
            return saved;
        });
    }

    @Transactional(readOnly = true)
    public List<FraudCase> listCases(CaseStatus status) {
        if (status != null) {
            return caseRepository.findByStatusOrderByUpdatedAtDesc(status);
        }
        return caseRepository.findTop100ByOrderByUpdatedAtDesc();
    }

    @Transactional(readOnly = true)
    public FraudCase getCase(String caseId) {
        return caseRepository.findByCaseId(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Case not found: " + caseId));
    }

    @Transactional
    public FraudCase updateCase(String caseId, CaseStatus status, String assignedTo, String notes, String actor, Boolean freezeAccount) {
        FraudCase fraudCase = getCase(caseId);
        String prev = fraudCase.getStatus().name();
        String effectiveActor = SecurityUtils.currentActor(actor);

        if (status != null) {
            fraudCase.setStatus(status);
            if (status == CaseStatus.RESOLVED_CONFIRMED_FRAUD || status == CaseStatus.RESOLVED_FALSE_POSITIVE) {
                fraudCase.setResolvedAt(Instant.now());
            }
        }
        if (assignedTo != null && !assignedTo.isBlank()) {
            fraudCase.setAssignedTo(assignedTo);
        }
        if (notes != null && !notes.isBlank()) {
            fraudCase.setResolutionNotes(notes);
        }

        FraudCase saved = caseRepository.save(fraudCase);
        auditService.record(
                "CASE",
                caseId,
                "CASE_UPDATED",
                effectiveActor,
                prev,
                saved.getStatus().name(),
                notes != null ? notes : "Case updated (assigned=" + saved.getAssignedTo() + ")");

        if (saved.getAlertId() != null && (saved.getStatus() == CaseStatus.RESOLVED_CONFIRMED_FRAUD || saved.getStatus() == CaseStatus.RESOLVED_FALSE_POSITIVE)) {
            AlertStatus alertTarget = saved.getStatus() == CaseStatus.RESOLVED_CONFIRMED_FRAUD
                    ? AlertStatus.RESOLVED : AlertStatus.DISMISSED;
            try {
                alertService.updateStatus(saved.getAlertId(), alertTarget, effectiveActor, "Synced from case " + caseId);
            } catch (ResourceNotFoundException ignored) {
            }
        }

        if (Boolean.TRUE.equals(freezeAccount) && saved.getStatus() == CaseStatus.RESOLVED_CONFIRMED_FRAUD) {
            accountService.updateAccountStatus(
                    saved.getAccountNumber(),
                    new UpdateAccountStatusRequest(AccountStatus.FROZEN, effectiveActor, "Frozen upon confirmed fraud in " + caseId));
        }

        return saved;
    }
}
