package com.fraudlens.account;

import com.fraudlens.account.AccountDtos.*;
import com.fraudlens.cases.AuditService;
import com.fraudlens.cases.CaseStatus;
import com.fraudlens.cases.FraudCaseRepository;
import com.fraudlens.security.SecurityUtils;
import com.fraudlens.config.GlobalExceptionHandler.DuplicateResourceException;
import com.fraudlens.config.GlobalExceptionHandler.ResourceNotFoundException;
import com.fraudlens.transaction.TransactionRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private final PlatformUserRepository userRepository;
    private final AccountRepository accountRepository;
    private final KnownDeviceRepository deviceRepository;
    private final TransactionRepository transactionRepository;
    private final FraudCaseRepository caseRepository;
    private final AuditService auditService;

    public AccountService(
            PlatformUserRepository userRepository,
            AccountRepository accountRepository,
            KnownDeviceRepository deviceRepository,
            TransactionRepository transactionRepository,
            FraudCaseRepository caseRepository,
            AuditService auditService) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.deviceRepository = deviceRepository;
        this.transactionRepository = transactionRepository;
        this.caseRepository = caseRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<PlatformUser> listUsers() {
        return userRepository.findAll();
    }

    @Transactional
    public PlatformUser createUser(CreateUserRequest req) {
        if (userRepository.findByEmail(req.email()).isPresent()) {
            throw new DuplicateResourceException("User email already exists: " + req.email());
        }
        PlatformUser user = new PlatformUser();
        user.setUserId("USR-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        user.setFullName(req.fullName());
        user.setEmail(req.email());
        user.setPhone(req.phone());
        user.setRole(req.role() != null ? req.role() : UserRole.CUSTOMER);
        user.setHomeCountry(req.homeCountry() != null ? req.homeCountry().toUpperCase() : "US");
        user.setKycVerified(req.kycVerified() == null || req.kycVerified());
        PlatformUser saved = userRepository.save(user);
        auditService.record("USER", saved.getUserId(), "USER_CREATED", "SYSTEM", null, saved.getRole().name(),
                "Registered platform user " + saved.getFullName());
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Account> listAccounts() {
        return accountRepository.findTop100ByOrderByUpdatedAtDesc();
    }

    @Transactional
    public Account createAccount(CreateAccountRequest req) {
        String accNum = (req.accountNumber() != null && !req.accountNumber().isBlank())
                ? req.accountNumber().trim()
                : "ACC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        if (accountRepository.existsByAccountNumber(accNum)) {
            throw new DuplicateResourceException("Account already exists: " + accNum);
        }

        PlatformUser owner = resolveOrCreateOwner(req);
        Account account = new Account();
        account.setAccountNumber(accNum);
        account.setOwner(owner);
        account.setAccountType(req.accountType() != null ? req.accountType().toUpperCase() : "CHECKING");
        account.setCurrency(req.currency() != null ? req.currency().toUpperCase() : "USD");
        account.setBalance(req.balance() != null ? req.balance() : new BigDecimal("10000.00"));
        account.setAvgTransactionAmount(req.avgTransactionAmount() != null ? req.avgTransactionAmount() : new BigDecimal("250.00"));
        account.setStdDevAmount(req.stdDevAmount() != null ? req.stdDevAmount() : new BigDecimal("120.00"));
        account.setTypicalCountry(req.typicalCountry() != null ? req.typicalCountry().toUpperCase() : owner.getHomeCountry());
        account.setRiskTier(req.riskTier() != null ? req.riskTier() : RiskTier.STANDARD);
        account.setStatus(AccountStatus.ACTIVE);

        Account saved = accountRepository.save(account);
        auditService.record("ACCOUNT", saved.getAccountNumber(), "ACCOUNT_CREATED", "SYSTEM", null,
                saved.getStatus().name(), "Created " + saved.getAccountType() + " account in " + saved.getCurrency());
        return saved;
    }

    private PlatformUser resolveOrCreateOwner(CreateAccountRequest req) {
        if (req.userId() != null && !req.userId().isBlank()) {
            return userRepository.findByUserId(req.userId())
                    .orElseThrow(() -> new ResourceNotFoundException("User not found: " + req.userId()));
        }
        String email = (req.email() != null && !req.email().isBlank())
                ? req.email()
                : "user-" + UUID.randomUUID().toString().substring(0, 8) + "@fraudlens.local";
        return userRepository.findByEmail(email).orElseGet(() -> {
            PlatformUser user = new PlatformUser();
            user.setUserId("USR-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            user.setFullName(req.fullName() != null && !req.fullName().isBlank() ? req.fullName() : "Account Holder");
            user.setEmail(email);
            user.setRole(UserRole.CUSTOMER);
            user.setHomeCountry(req.typicalCountry() != null ? req.typicalCountry().toUpperCase() : "US");
            user.setKycVerified(true);
            return userRepository.save(user);
        });
    }

    @Transactional(readOnly = true)
    public Account getAccount(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + accountNumber));
    }

    @Transactional(readOnly = true)
    public AccountProfileResponse getAccountProfile(String accountNumber) {
        Account account = getAccount(accountNumber);
        List<KnownDevice> devices = deviceRepository.findByAccountNumberOrderByLastSeenAtDesc(accountNumber);
        int recentTxCount = transactionRepository.findTop50BySourceAccountOrderByTimestampDesc(accountNumber).size();
        long openCases = caseRepository.findByAccountNumberOrderByUpdatedAtDesc(accountNumber).stream()
                .filter(c -> c.getStatus() == CaseStatus.OPEN || c.getStatus() == CaseStatus.IN_REVIEW || c.getStatus() == CaseStatus.ESCALATED)
                .count();
        return new AccountProfileResponse(account, devices, recentTxCount, openCases);
    }

    @Transactional
    public Account updateAccountStatus(String accountNumber, UpdateAccountStatusRequest req) {
        Account account = getAccount(accountNumber);
        String prev = account.getStatus().name();
        account.setStatus(req.status());
        if (req.status() == AccountStatus.FROZEN || req.status() == AccountStatus.UNDER_REVIEW) {
            account.setRiskTier(RiskTier.HIGH_RISK);
        }
        Account saved = accountRepository.save(account);
        auditService.record(
                "ACCOUNT",
                accountNumber,
                "ACCOUNT_STATUS_CHANGED",
                SecurityUtils.currentActor(req.actor()),
                prev,
                req.status().name(),
                req.reason() != null ? req.reason() : "Manual status transition");
        return saved;
    }

    @Transactional
    public KnownDevice registerDevice(String accountNumber, RegisterDeviceRequest req) {
        getAccount(accountNumber);
        KnownDevice device = deviceRepository.findByAccountNumberAndDeviceId(accountNumber, req.deviceId())
                .orElseGet(KnownDevice::new);
        boolean isNew = device.getId() == null;
        device.setAccountNumber(accountNumber);
        device.setDeviceId(req.deviceId());
        device.setDeviceLabel(req.deviceLabel() != null ? req.deviceLabel() : "Registered Device");
        device.setOs(req.os() != null ? req.os() : "Unknown");
        device.setIpAddress(req.ipAddress());
        device.setCountry(req.country() != null ? req.country().toUpperCase() : "US");
        device.setTrusted(req.trusted() == null || req.trusted());
        device.setLastSeenAt(Instant.now());
        KnownDevice saved = deviceRepository.save(device);
        auditService.record(
                "DEVICE",
                accountNumber + ":" + req.deviceId(),
                isNew ? "DEVICE_REGISTERED" : "DEVICE_UPDATED",
                SecurityUtils.currentActor(req.actor()),
                null,
                saved.isTrusted() ? "TRUSTED" : "UNTRUSTED",
                saved.getDeviceLabel() + " (" + saved.getCountry() + ")");
        return saved;
    }

    @Transactional
    public Account getOrAutoProvisionAccount(String accountNumber, String country, BigDecimal initialBalance, boolean synthetic) {
        return accountRepository.findByAccountNumber(accountNumber).orElseGet(() -> {
            Account account = new Account();
            account.setAccountNumber(accountNumber);
            account.setAccountType(accountNumber.startsWith("M") ? "MERCHANT" : "WALLET");
            account.setCurrency("USD");
            account.setBalance(initialBalance != null && initialBalance.compareTo(BigDecimal.ZERO) > 0
                    ? initialBalance : new BigDecimal("15000.00"));
            account.setAvgTransactionAmount(new BigDecimal("320.00"));
            account.setStdDevAmount(new BigDecimal("160.00"));
            account.setTypicalCountry(country != null && !country.isBlank() ? country.toUpperCase() : "US");
            account.setStatus(AccountStatus.ACTIVE);
            account.setRiskTier(RiskTier.STANDARD);
            account.setSyntheticProfile(synthetic);
            return accountRepository.save(account);
        });
    }

    @Transactional
    public void recordTransactionMetrics(Account account, BigDecimal amount, boolean flagged, String deviceId, String ipAddress, String country) {
        long prevCount = account.getTotalTransactions();
        account.setTotalTransactions(prevCount + 1);
        if (flagged) {
            account.setFlaggedTransactions(account.getFlaggedTransactions() + 1);
            if (account.getFlaggedTransactions() >= 3 && account.getRiskTier() != RiskTier.HIGH_RISK) {
                account.setRiskTier(RiskTier.ELEVATED);
            }
        } else if (amount != null && amount.compareTo(BigDecimal.ZERO) > 0) {
            // Update running exponential moving baseline on legitimate activity
            BigDecimal weightPrev = new BigDecimal("0.85");
            BigDecimal weightCurr = new BigDecimal("0.15");
            BigDecimal updatedAvg = account.getAvgTransactionAmount().multiply(weightPrev)
                    .add(amount.multiply(weightCurr))
                    .setScale(2, RoundingMode.HALF_UP);
            account.setAvgTransactionAmount(updatedAvg);
        }
        accountRepository.save(account);

        if (!flagged && deviceId != null && !deviceId.isBlank()) {
            deviceRepository.findByAccountNumberAndDeviceId(account.getAccountNumber(), deviceId)
                    .ifPresent(existing -> {
                        existing.setLastSeenAt(Instant.now());
                        if (ipAddress != null) {
                            existing.setIpAddress(ipAddress);
                        }
                        if (country != null) {
                            existing.setCountry(country.toUpperCase());
                        }
                        deviceRepository.save(existing);
                    });
        }
    }
}
