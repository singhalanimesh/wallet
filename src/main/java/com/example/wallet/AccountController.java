package com.example.wallet;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.wallet.request.DepositRequest;
import com.example.wallet.request.TransferRequest;
import com.example.wallet.request.WithdrawalRequest;
import com.example.wallet.response.AccountResponse;
import com.example.wallet.response.EntryResponse;
import com.example.wallet.response.LedgerPageResponse;
import com.example.wallet.response.LedgerResponse;
import com.example.wallet.response.TransferResponse;

import jakarta.validation.Valid;

@RestController
public class AccountController {

    private AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/accounts/{id}")
    public ResponseEntity<AccountResponse> getAccount(@PathVariable long id, @RequestParam String ownerId) {
        Account account = accountService.getAccount(ownerId, id);
        return ResponseEntity.ok(new AccountResponse(account.getId(), account.getBalanceCents()));
    }

    @GetMapping("/accounts")
    public ResponseEntity<List<AccountResponse>> getAllAccountsByOwnerId(@RequestParam String ownerId) {
        List<Account> accounts = accountService.getAllAccountsByOwnerId(ownerId);
        return ResponseEntity.ok(accounts.stream()
                .map(account -> new AccountResponse(account.getId(), account.getBalanceCents())).toList());
    }

    @GetMapping("/accounts/{id}/entries")
    public ResponseEntity<LedgerPageResponse> getAllEntriesByAccountId(
            @PathVariable long id,
            @RequestParam String ownerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<LedgerEntry> result = accountService.getAllEntries(ownerId, id, page, size);
        List<LedgerResponse> entries = result.getContent().stream()
                .map(e -> new LedgerResponse(e.getId(), e.getAccountId(), e.getEntryType(), e.getAmountCents(), e.getBalanceAfterCents(), e.getTransferId(), e.getCreatedAt())).toList();
        return ResponseEntity.ok(new LedgerPageResponse(entries, result.getNumber(),
                result.getSize(), result.getTotalElements(), result.getTotalPages()));
    }

    @PostMapping("/accounts")
    public ResponseEntity<AccountResponse> createAccount(@RequestParam String ownerId) {
        Account account = accountService.createAccount(ownerId);
        return ResponseEntity.status(HttpStatus.CREATED).body(new AccountResponse(account.getId(), account.getBalanceCents()));
    }

    @PostMapping("/accounts/{id}/deposits")
    public ResponseEntity<EntryResponse> deposit(@PathVariable long id, @RequestParam String ownerId, @Valid @RequestBody DepositRequest depositRequest) {
        LedgerEntry entry = accountService.deposit(id, ownerId, depositRequest.amountCents());
        return ResponseEntity.status(HttpStatus.CREATED).body(new EntryResponse(entry.getId(), entry.getAccountId(), entry.getEntryType(), entry.getAmountCents(), entry.getBalanceAfterCents()));
    }

    @PostMapping("/accounts/{id}/withdrawals")
    public ResponseEntity<EntryResponse> withdraw(@PathVariable long id, @RequestParam String ownerId, @Valid @RequestBody WithdrawalRequest withdrawalRequest) {
        LedgerEntry entry = accountService.withdrawal(id, ownerId, withdrawalRequest.amountCents());
        return ResponseEntity.status(HttpStatus.CREATED).body(new EntryResponse(entry.getId(), entry.getAccountId(), entry.getEntryType(), entry.getAmountCents(), entry.getBalanceAfterCents()));
    }

    @PostMapping("/accounts/{id}/transfers")
    public ResponseEntity<TransferResponse> transfer(@PathVariable long id, @Valid @RequestBody TransferRequest transferRequest, @RequestParam String ownerId) {
        LedgerEntry entry = accountService.transfer(transferRequest.toAccountId(), id, ownerId, transferRequest.amountCents()).stream().filter(e -> e.getEntryType() == EntryType.TRANSFER_OUT).findFirst().orElseThrow(() -> new RuntimeException("Transfer entry not found"));
        return ResponseEntity.status(HttpStatus.CREATED).body(new TransferResponse(entry.getId(), entry.getAccountId(), entry.getEntryType(), entry.getAmountCents(), entry.getBalanceAfterCents(), entry.getTransferId()));
    }
}
