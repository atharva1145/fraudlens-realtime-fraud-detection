package com.fraudlens.transaction;

import com.fraudlens.account.Account;
import com.fraudlens.account.AccountRepository;
import com.fraudlens.account.AccountService;
import com.fraudlens.account.AccountStatus;
import com.fraudlens.config.GlobalExceptionHandler.DomainValidationException;
import com.fraudlens.config.GlobalExceptionHandler.DuplicateResourceException;
import java.math.BigDecimal;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class TransactionValidationService {

    private static final Set<String> SUPPORTED_CURRENCIES = Set.of(
            "USD", "EUR", "GBP", "INR", "CAD", "AUD", "SGD", "JPY", "CHF", "AED");

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final AccountService accountService;

    public TransactionValidationService(
            TransactionRepository transactionRepository,
            AccountRepository accountRepository,
            AccountService accountService) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.accountService = accountService;
    }

    public Account validateAndResolveSourceAccount(TransactionIngestionRequest req, String resolvedTxId) {
        if (transactionRepository.existsByTransactionId(resolvedTxId)) {
            throw new DuplicateResourceException("Duplicate transactionId: " + resolvedTxId);
        }
        if (req.idempotencyKey() != null && !req.idempotencyKey().isBlank()
                && transactionRepository.findByIdempotencyKey(req.idempotencyKey().trim()).isPresent()) {
            throw new DuplicateResourceException("Duplicate idempotencyKey: " + req.idempotencyKey());
        }
        if (req.amount() == null || req.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new DomainValidationException("Transaction amount must be strictly positive");
        }
        if (req.amount().compareTo(new BigDecimal("100000000.00")) > 0) {
            throw new DomainValidationException("Transaction amount exceeds single-event ingestion ceiling");
        }
        String currency = req.currency() != null ? req.currency().trim().toUpperCase() : "USD";
        if (!SUPPORTED_CURRENCIES.contains(currency)) {
            throw new DomainValidationException("Unsupported ISO currency code: " + currency);
        }
        if (req.sourceAccount().trim().equalsIgnoreCase(req.destinationAccount().trim())) {
            throw new DomainValidationException("sourceAccount and destinationAccount cannot be identical");
        }

        boolean autoProvision = req.autoProvisionAccounts() == null || req.autoProvisionAccounts();
        Account sourceAccount;
        if (autoProvision) {
            boolean synthetic = req.datasetSource() != null && !"LIVE_API".equalsIgnoreCase(req.datasetSource());
            sourceAccount = accountService.getOrAutoProvisionAccount(
                    req.sourceAccount().trim(),
                    req.country(),
                    req.oldBalanceOrig(),
                    synthetic);
        } else {
            sourceAccount = accountRepository.findByAccountNumber(req.sourceAccount().trim())
                    .orElseThrow(() -> new DomainValidationException(
                            "Unknown sourceAccount (autoProvisionAccounts=false): " + req.sourceAccount()));
        }

        if (sourceAccount.getStatus() == AccountStatus.CLOSED) {
            throw new DomainValidationException("Source account is CLOSED and cannot submit transactions");
        }
        return sourceAccount;
    }
}
