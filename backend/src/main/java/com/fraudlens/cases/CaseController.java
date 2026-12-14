package com.fraudlens.cases;

import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class CaseController {

    private final CaseManagementService caseService;
    private final AuditService auditService;

    public CaseController(CaseManagementService caseService, AuditService auditService) {
        this.caseService = caseService;
        this.auditService = auditService;
    }

    @GetMapping("/cases")
    public List<FraudCase> listCases(@RequestParam(required = false) CaseStatus status) {
        return caseService.listCases(status);
    }

    @GetMapping("/cases/{caseId}")
    public FraudCase getCase(@PathVariable String caseId) {
        return caseService.getCase(caseId);
    }

    @PatchMapping("/cases/{caseId}")
    public FraudCase updateCase(@PathVariable String caseId, @RequestBody UpdateCaseRequest request) {
        return caseService.updateCase(
                caseId,
                request.status(),
                request.assignedTo(),
                request.resolutionNotes(),
                request.actor(),
                request.freezeAccount());
    }

    @GetMapping("/audit-logs")
    public List<AuditLog> getAuditLogs(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId) {
        if (entityType != null && entityId != null) {
            return auditService.getLogsForEntity(entityType, entityId);
        }
        return auditService.getRecentLogs();
    }

    public record UpdateCaseRequest(
            CaseStatus status,
            String assignedTo,
            String resolutionNotes,
            String actor,
            Boolean freezeAccount
    ) {
    }
}
