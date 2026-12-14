package com.fraudlens.account;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.List;

public final class AccountDtos {

    private AccountDtos() {
    }

    public record CreateUserRequest(
            @NotBlank String fullName,
            @NotBlank @Email String email,
            String phone,
            UserRole role,
            String homeCountry,
            Boolean kycVerified
    ) {
    }

    public record CreateAccountRequest(
            String accountNumber,
            String userId,
            String fullName,
            String email,
            String accountType,
            String currency,
            @PositiveOrZero BigDecimal balance,
            @PositiveOrZero BigDecimal avgTransactionAmount,
            @PositiveOrZero BigDecimal stdDevAmount,
            String typicalCountry,
            RiskTier riskTier
    ) {
    }

    public record UpdateAccountStatusRequest(
            @NotNull AccountStatus status,
            String actor,
            String reason
    ) {
    }

    public record RegisterDeviceRequest(
            @NotBlank String deviceId,
            String deviceLabel,
            String os,
            String ipAddress,
            String country,
            Boolean trusted,
            String actor
    ) {
    }

    public record AccountProfileResponse(
            Account account,
            List<KnownDevice> knownDevices,
            int recentTransactionsCount,
            long openCasesCount
    ) {
    }
}
