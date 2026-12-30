package com.example.wallet;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.wallet.request.DepositRequest;
import com.example.wallet.request.TransferRequest;
import com.example.wallet.request.WithdrawalRequest;
import com.example.wallet.response.AccountResponse;
import com.example.wallet.response.EntryResponse;
import com.example.wallet.response.LedgerPageResponse;
import com.example.wallet.response.LedgerResponse;
import com.example.wallet.response.StoredResponse;
import com.example.wallet.response.TransferResponse;

import jakarta.validation.Valid;
import tools.jackson.databind.ObjectMapper;

@RestController
public class AccountController {

    private final AccountService accountService;
    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;

    public AccountController(AccountService accountService, IdempotencyService idempotencyService,
            ObjectMapper objectMapper) {
        this.accountService = accountService;
        this.idempotencyService = idempotencyService;
        this.objectMapper = objectMapper;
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
                .map(e -> new LedgerResponse(e.getId(), e.getAccountId(), e.getEntryType(), e.getAmountCents(),
                        e.getBalanceAfterCents(), e.getTransferId(), e.getCreatedAt()))
                .toList();
        return ResponseEntity.ok(new LedgerPageResponse(entries, result.getNumber(),
                result.getSize(), result.getTotalElements(), result.getTotalPages()));
    }

    @PostMapping("/accounts")
public ResponseEntity<String> createAccount(@RequestParam String ownerId,
        @RequestHeader("Idempotency-Key") String idempotencyKey) {
    String requestHash = IdempotencyService.hash("CREATE_ACCOUNT|" + ownerId);

    StoredResponse result = idempotencyService.execute(ownerId, idempotencyKey, requestHash, () -> {
        Account account = accountService.createAccount(ownerId);
        AccountResponse body = new AccountResponse(account.getId(), account.getBalanceCents());
        return new StoredResponse(HttpStatus.CREATED.value(), objectMapper.writeValueAsString(body));
    });

    return ResponseEntity.status(result.status())
            .contentType(MediaType.APPLICATION_JSON)
            .body(result.body());
}

    @PostMapping("/accounts/{id}/deposits")
    public ResponseEntity<String> deposit(@PathVariable long id, @RequestParam String ownerId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody DepositRequest depositRequest) {
        String requestHash = IdempotencyService.hash("DEPOSIT|" + id + "|" + depositRequest.amountCents());

        StoredResponse result = idempotencyService.execute(ownerId, idempotencyKey, requestHash, () -> {
            LedgerEntry entry = accountService.deposit(id, ownerId, depositRequest.amountCents());
            EntryResponse body = new EntryResponse(entry.getId(), entry.getAccountId(), entry.getEntryType(),
                    entry.getAmountCents(), entry.getBalanceAfterCents());
            return new StoredResponse(HttpStatus.CREATED.value(), objectMapper.writeValueAsString(body));
        });

        return ResponseEntity.status(result.status())
                .contentType(MediaType.APPLICATION_JSON)
                .body(result.body());
    }

    @PostMapping("/accounts/{id}/withdrawals")
    public ResponseEntity<String> withdraw(@PathVariable long id, @RequestParam String ownerId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody WithdrawalRequest withdrawalRequest) {
        String requestHash = IdempotencyService.hash("WITHDRAWAL|" + id + "|" + withdrawalRequest.amountCents());

        StoredResponse result = idempotencyService.execute(ownerId, idempotencyKey, requestHash, () -> {
            LedgerEntry entry = accountService.withdrawal(id, ownerId, withdrawalRequest.amountCents());
            EntryResponse body = new EntryResponse(entry.getId(), entry.getAccountId(), entry.getEntryType(),
                    entry.getAmountCents(), entry.getBalanceAfterCents());
            return new StoredResponse(HttpStatus.CREATED.value(), objectMapper.writeValueAsString(body));
        });

        return ResponseEntity.status(result.status())
                .contentType(MediaType.APPLICATION_JSON)
                .body(result.body());
    }

    @PostMapping("/accounts/{id}/transfers")
    public ResponseEntity<String> transfer(@PathVariable long id, @Valid @RequestBody TransferRequest transferRequest,
            @RequestParam String ownerId, @RequestHeader("Idempotency-Key") String idempotencyKey) {
        String requestHash = IdempotencyService
                .hash("TRANSFER|" + id + "|" + transferRequest.toAccountId() + "|" + transferRequest.amountCents());

        StoredResponse result = idempotencyService.execute(ownerId, idempotencyKey, requestHash, () -> {
            LedgerEntry entry = accountService
                    .transfer(transferRequest.toAccountId(), id, ownerId, transferRequest.amountCents()).stream()
                    .filter(e -> e.getEntryType() == EntryType.TRANSFER_OUT).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Transfer did not produce an outgoing ledger entry"));
            TransferResponse body = new TransferResponse(entry.getId(), entry.getAccountId(), entry.getEntryType(),
                    entry.getAmountCents(), entry.getBalanceAfterCents(), entry.getTransferId());
            return new StoredResponse(HttpStatus.CREATED.value(), objectMapper.writeValueAsString(body));
        });

        return ResponseEntity.status(result.status())
                .contentType(MediaType.APPLICATION_JSON)
                .body(result.body());
    }
}
