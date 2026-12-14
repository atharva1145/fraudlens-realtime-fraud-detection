package com.fraudlens.transaction;

import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class TransactionController {

    private final TransactionProcessingService processingService;

    public TransactionController(TransactionProcessingService processingService) {
        this.processingService = processingService;
    }

    @PostMapping("/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionEvaluationResponse ingestTransaction(@Valid @RequestBody TransactionIngestionRequest request) {
        return processingService.ingestAndEvaluate(request);
    }

    @PostMapping("/transactions/batch")
    @ResponseStatus(HttpStatus.CREATED)
    public List<TransactionEvaluationResponse> ingestBatch(@Valid @RequestBody List<TransactionIngestionRequest> requests) {
        return processingService.ingestBatch(requests);
    }

    @GetMapping("/transactions")
    public List<TransactionRecord> listTransactions(
            @RequestParam(required = false) Boolean flaggedOnly,
            @RequestParam(required = false) String accountNumber) {
        return processingService.listTransactions(flaggedOnly, accountNumber);
    }

    @GetMapping("/transactions/{transactionId}")
    public TransactionRecord getTransaction(@PathVariable String transactionId) {
        return processingService.getTransaction(transactionId);
    }

    /**
     * Optional Sandbox Payment Gateway endpoint demonstrating experimental pre-authorization
     * fraud scoring without connecting to real banking/card networks.
     */
    @PostMapping("/sandbox-gateway/authorize")
    public Map<String, Object> sandboxAuthorize(@Valid @RequestBody SandboxPaymentRequest req) {
        TransactionIngestionRequest txReq = new TransactionIngestionRequest(
                "SBX-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                req.idempotencyKey(),
                req.sourceAccount(),
                req.merchantAccount() != null && !req.merchantAccount().isBlank() ? req.merchantAccount() : "MERCH-SANDBOX-01",
                TransactionType.CARD_PURCHASE,
                Channel.SANDBOX_GATEWAY,
                req.amount(),
                req.currency() != null ? req.currency() : "USD",
                null, null, null, null,
                req.deviceId(),
                req.ipAddress(),
                req.country(),
                req.city(),
                req.merchantCategory(),
                req.merchantName(),
                "SANDBOX_GATEWAY",
                null,
                Instant.now(),
                null,
                true
        );

        TransactionEvaluationResponse eval = processingService.ingestAndEvaluate(txReq);
        String gatewaySimulationOutcome = switch (eval.verdict()) {
            case MONITOR_ALLOW -> "SANDBOX_APPROVED";
            case STEP_UP_CHALLENGE -> "SANDBOX_3DS_CHALLENGE_REQUIRED";
            case HOLD_FOR_REVIEW -> "SANDBOX_HELD_FOR_ANALYST_REVIEW";
            case BLOCK_RECOMMENDED -> "SANDBOX_DECLINED_BY_RISK_POLICY";
        };

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("sandboxAuthorizationCode", gatewaySimulationOutcome);
        response.put("actualBankingAuthorization", false);
        response.put("environment", "EXPERIMENTAL_SANDBOX_GATEWAY");
        response.put("disclaimer", eval.disclaimer());
        response.put("fraudEvaluation", eval);
        return response;
    }

    public record SandboxPaymentRequest(
            String idempotencyKey,
            String sourceAccount,
            String merchantAccount,
            BigDecimal amount,
            String currency,
            String deviceId,
            String ipAddress,
            String country,
            String city,
            String merchantCategory,
            String merchantName
    ) {
    }
}
