package com.fraudlens.account;

import com.fraudlens.account.AccountDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/users")
    public List<PlatformUser> listUsers() {
        return accountService.listUsers();
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public PlatformUser createUser(@Valid @RequestBody CreateUserRequest request) {
        return accountService.createUser(request);
    }

    @GetMapping("/accounts")
    public List<Account> listAccounts() {
        return accountService.listAccounts();
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public Account createAccount(@Valid @RequestBody CreateAccountRequest request) {
        return accountService.createAccount(request);
    }

    @GetMapping("/accounts/{accountNumber}")
    public AccountProfileResponse getAccountProfile(@PathVariable String accountNumber) {
        return accountService.getAccountProfile(accountNumber);
    }

    @PatchMapping("/accounts/{accountNumber}/status")
    public Account updateAccountStatus(
            @PathVariable String accountNumber,
            @Valid @RequestBody UpdateAccountStatusRequest request) {
        return accountService.updateAccountStatus(accountNumber, request);
    }

    @PostMapping("/accounts/{accountNumber}/devices")
    @ResponseStatus(HttpStatus.CREATED)
    public KnownDevice registerDevice(
            @PathVariable String accountNumber,
            @Valid @RequestBody RegisterDeviceRequest request) {
        return accountService.registerDevice(accountNumber, request);
    }
}
