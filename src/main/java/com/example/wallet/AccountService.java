package com.example.wallet;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

import com.example.wallet.exceptions.AccountNotFoundException;
import com.example.wallet.exceptions.SameAccountException;

@Service
public class AccountService {
    private final AccountRepository accountRepository;
    private final LedgerRepository ledgerRepository;
    private static final int MAX_PAGE_SIZE = 100;

    public AccountService(AccountRepository accountRepository, LedgerRepository ledgerRepository) {
        this.accountRepository = accountRepository;
        this.ledgerRepository = ledgerRepository;
    }

    public Account createAccount(String ownerId) {
        return accountRepository.save(new Account(ownerId));
    }

    @Transactional(readOnly = true)
    public List<BalanceMismatch> findBalanceMismatches() {
        return accountRepository.findBalanceMismatches();
    }

    @Transactional
    public LedgerEntry deposit(long id, String ownerId, long amountCents) {
        Account account = accountRepository.findLockByOwnerIdAndId(ownerId, id)
                .orElseThrow(() -> new AccountNotFoundException());

        long balanceCents = account.deposit(amountCents);
        accountRepository.save(account);
        return ledgerRepository.save(new LedgerEntry(id, EntryType.DEPOSIT, amountCents, balanceCents));
    }

    @Transactional
    public LedgerEntry withdrawal(long id, String ownerId, long amountCents) {
        if (amountCents <= 0)
            throw new IllegalArgumentException("Withdrawal amount must be greater than 0");
        Account account = accountRepository.findLockByOwnerIdAndId(ownerId, id)
                .orElseThrow(() -> new AccountNotFoundException());
        long balanceCents = account.withdrawal(amountCents);
        accountRepository.save(account);
        return ledgerRepository.save(new LedgerEntry(id, EntryType.WITHDRAWAL, -amountCents, balanceCents));
    }

    @Transactional
    public List<LedgerEntry> transfer(long toAccountId, long fromAccountId, String fromOwnerId, long amountCents) {
        if (toAccountId == fromAccountId)
            throw new SameAccountException();
        else if (amountCents <= 0)
            throw new IllegalArgumentException("Transfer amount must be greater than zero.");
        Account toAccount;
        Account fromAccount;
        if (!accountRepository.findById(fromAccountId)
                .orElseThrow(() -> new AccountNotFoundException()).getOwnerId().equals(fromOwnerId)) {
            throw new AccountNotFoundException();
        }
        if (toAccountId < fromAccountId) {
            toAccount = accountRepository.findLockById(toAccountId)
                    .orElseThrow(() -> new AccountNotFoundException());
            fromAccount = accountRepository.findLockById(fromAccountId)
                    .orElseThrow(() -> new AccountNotFoundException());
        } else {
            fromAccount = accountRepository.findLockById(fromAccountId)
                    .orElseThrow(() -> new AccountNotFoundException());
            toAccount = accountRepository.findLockById(toAccountId)
                    .orElseThrow(() -> new AccountNotFoundException());
        }

        UUID transferId = UUID.randomUUID();

        long fromBalanceCents = fromAccount.withdrawal(amountCents);
        long toBalanceCents = toAccount.deposit(amountCents);

        List<LedgerEntry> entries = new ArrayList<>();
        entries.add(ledgerRepository
                .save(new LedgerEntry(fromAccountId, EntryType.TRANSFER_OUT, -amountCents, transferId,
                        fromBalanceCents)));
        entries.add(ledgerRepository
                .save(new LedgerEntry(toAccountId, EntryType.TRANSFER_IN, amountCents, transferId, toBalanceCents)));

        accountRepository.save(fromAccount);
        accountRepository.save(toAccount);
        return entries;
    }

    public Account getAccount(String ownerId, long id) {
        return accountRepository.findByOwnerIdAndId(ownerId, id).orElseThrow(() -> new AccountNotFoundException());
    }

    public List<Account> getAllAccountsByOwnerId(String ownerId) {
        return accountRepository.findAllByOwnerId(ownerId);
    }

    public Page<LedgerEntry> getAllEntries(String ownerId, long id, int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Page must not be negative");
        }
        if (size <= 0) {
            throw new IllegalArgumentException("Size must be greater than zero");
        }
        Account account = accountRepository.findByOwnerIdAndId(ownerId, id)
                .orElseThrow(AccountNotFoundException::new);
        Pageable pageable = PageRequest.of(page, Math.min(size, MAX_PAGE_SIZE),
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        return ledgerRepository.findAllByAccountId(id, pageable);
    }
}