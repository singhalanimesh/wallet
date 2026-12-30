package com.example.wallet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.ArgumentMatchers.eq;

import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.example.wallet.exceptions.AccountNotFoundException;
import com.example.wallet.exceptions.InsufficientFundsException;
import com.example.wallet.exceptions.SameAccountException;

public class AccountServiceTest {

    @Test
    public void accountCreationTest() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);
        accountService.createAccount("some-owner");
        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).save(captor.capture());

        assertEquals("some-owner", captor.getValue().getOwnerId());
        assertEquals(0L, captor.getValue().getBalanceCents());
    }

    @Test
    public void accountCreationWithBlankownerIdTest() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);
        assertThrows(IllegalArgumentException.class, () -> accountService.createAccount(""));
        verify(accountRepository, never()).save(any(Account.class));

    }

    @Test
    public void depositAccountNotFoundTest() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);
        assertThrows(AccountNotFoundException.class, () -> accountService.deposit(1L, "owner1", 1000L));
        verify(ledgerRepository, never()).save(any(LedgerEntry.class));
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    public void deositZeroAmoutDoesntUpdateBalanceAndSaveLedgerEntry() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account account = new Account("owner");
        when(accountRepository.findLockByOwnerIdAndId("owner", 1L)).thenReturn(Optional.of(account));

        assertThrows(IllegalArgumentException.class, () -> accountService.deposit(1L, "owner", 0L));
        assertEquals(0L, account.getBalanceCents());
        verify(ledgerRepository, never()).save(any(LedgerEntry.class));
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    public void depositUpdatesBalanceAndWritesLedgerEntry() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account account = new Account("owner");
        account.deposit(500);
        when(accountRepository.findLockByOwnerIdAndId("owner", 1L)).thenReturn(Optional.of(account));

        accountService.deposit(1L, "owner", 1000L);
        assertEquals(1500L, account.getBalanceCents());
        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerRepository).save(captor.capture());
        verify(accountRepository).save(account);
        assertEquals(1L, captor.getValue().getAccountId());
        assertEquals(EntryType.DEPOSIT, captor.getValue().getEntryType());
        assertEquals(1000L, captor.getValue().getAmountCents());
        assertEquals(1500L, captor.getValue().getBalanceAfterCents());
    }

    @Test
    public void withdrawalAccountNotFoundTest() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);
        assertThrows(AccountNotFoundException.class, () -> accountService.withdrawal(1L, "owner1", 1000L));
        verify(ledgerRepository, never()).save(any(LedgerEntry.class));
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    public void withdrawalTooMuchFromAccountThrowsException() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account account = new Account("owner");
        account.deposit(500L);
        when(accountRepository.findLockByOwnerIdAndId("owner", 1L)).thenReturn(Optional.of(account));

        assertThrows(InsufficientFundsException.class, () -> accountService.withdrawal(1L, "owner", 900L));
        verify(accountRepository, never()).save(any(Account.class));
        verify(ledgerRepository, never()).save(any(LedgerEntry.class));
        assertEquals(500L, account.getBalanceCents());
    }

    @Test
    public void withdrawalUpdatesBalanceAndWritesLedgerEntry() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account account = new Account("owner");
        account.deposit(5000L);
        when(accountRepository.findLockByOwnerIdAndId("owner", 1L)).thenReturn(Optional.of(account));

        accountService.withdrawal(1L, "owner", 1000L);
        assertEquals(4000L, account.getBalanceCents());
        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerRepository).save(captor.capture());
        verify(accountRepository).save(account);
        assertEquals(1L, captor.getValue().getAccountId());
        assertEquals(EntryType.WITHDRAWAL, captor.getValue().getEntryType());
        assertEquals(-1000L, captor.getValue().getAmountCents());
        assertEquals(4000L, captor.getValue().getBalanceAfterCents());
    }

    @Test
    public void withdrawalZeroOrNegativeAmountThrowsException() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        assertThrows(IllegalArgumentException.class, () -> accountService.withdrawal(1L, "owner", 0L));
        assertThrows(IllegalArgumentException.class, () -> accountService.withdrawal(1L, "owner", -100L));

        verify(accountRepository, never()).findLockByOwnerIdAndId(any(), any());
        verify(ledgerRepository, never()).save(any(LedgerEntry.class));
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    public void withdrawalWithExactZeroLeftTest() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account account = new Account("owner");
        account.deposit(1000L);
        account.deposit(500L);
        when(accountRepository.findLockByOwnerIdAndId("owner", 1L)).thenReturn(Optional.of(account));

        accountService.withdrawal(1L, "owner", 1500L);
        assertEquals(0L, account.getBalanceCents());
        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerRepository).save(captor.capture());
        assertEquals(1L, captor.getValue().getAccountId());
        assertEquals(EntryType.WITHDRAWAL, captor.getValue().getEntryType());
        assertEquals(-1500L, captor.getValue().getAmountCents());
        assertEquals(0L, captor.getValue().getBalanceAfterCents());

        verify(accountRepository).save(account);
    }

    @Test
    public void transferToSameAccountThrowsException() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        assertThrows(SameAccountException.class, () -> accountService.transfer(1L, 1L, "owner", 1000L));
        verify(accountRepository, never()).save(any(Account.class));
        verify(ledgerRepository, never()).save(any(LedgerEntry.class));

    }

    @Test
    public void validTransferTest() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account fromAccount = new Account("owner");
        fromAccount.deposit(2000L);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(fromAccount));
        when(accountRepository.findLockById(1L)).thenReturn(Optional.of(fromAccount));

        Account toAccount = new Account("owner2");
        when(accountRepository.findById(2L)).thenReturn(Optional.of(toAccount));
        when(accountRepository.findLockById(2L)).thenReturn(Optional.of(toAccount));

        accountService.transfer(2L, 1L, "owner", 1100L);

        verify(accountRepository).save(fromAccount);
        verify(accountRepository).save(toAccount);
        assertEquals(900L, fromAccount.getBalanceCents());
        assertEquals(1100L, toAccount.getBalanceCents());

        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerRepository, times(2)).save(captor.capture());
        List<LedgerEntry> saved = captor.getAllValues();

        LedgerEntry out = saved.stream()
                .filter(e -> e.getEntryType() == EntryType.TRANSFER_OUT)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no TRANSFER_OUT entry was saved"));
        LedgerEntry in = saved.stream()
                .filter(e -> e.getEntryType() == EntryType.TRANSFER_IN)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no TRANSFER_IN entry was saved"));

        assertEquals(2, saved.size());

        assertEquals(1L, out.getAccountId());
        assertEquals(-1100L, out.getAmountCents());
        assertEquals(900L, out.getBalanceAfterCents());

        assertEquals(2L, in.getAccountId());
        assertEquals(1100L, in.getAmountCents());
        assertEquals(1100L, in.getBalanceAfterCents());

        assertNotNull(out.getTransferId());
        assertEquals(out.getTransferId(), in.getTransferId());
    }

    @Test
    public void transferFromAccountNotFoundThrowsException() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        when(accountRepository.findById(1L)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> accountService.transfer(2L, 1L, "owner", 1000L));
        verify(accountRepository, never()).findLockById(any());
        verify(ledgerRepository, never()).save(any(LedgerEntry.class));
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    public void transferToAccountNotFoundThrowsException() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        when(accountRepository.findById(1L)).thenReturn(Optional.of(new Account("owner")));
        when(accountRepository.findLockById(1L)).thenReturn(Optional.of(new Account("owner")));
        when(accountRepository.findLockById(2L)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> accountService.transfer(2L, 1L, "owner", 1000L));
        verify(ledgerRepository, never()).save(any(LedgerEntry.class));
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    public void transferTooMuchFromAccountThrowsException() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account fromAccount = new Account("owner");
        fromAccount.deposit(500L);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(fromAccount));
        when(accountRepository.findLockById(1L)).thenReturn(Optional.of(fromAccount));

        Account toAccount = new Account("owner2");
        toAccount.deposit(1000L);
        when(accountRepository.findById(2L)).thenReturn(Optional.of(toAccount));
        when(accountRepository.findLockById(2L)).thenReturn(Optional.of(toAccount));

        assertThrows(InsufficientFundsException.class, () -> accountService.transfer(2L, 1L, "owner", 1000L));
        verify(accountRepository, never()).save(any(Account.class));
        verify(ledgerRepository, never()).save(any(LedgerEntry.class));
        assertEquals(500L, fromAccount.getBalanceCents());
        assertEquals(1000L, toAccount.getBalanceCents());
    }

    @Test
    public void transferFromAccountNotOwnedByOwnerIdThrowsException() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account fromAccount = new Account("owner");
        fromAccount.deposit(500L);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(fromAccount));

        assertThrows(AccountNotFoundException.class, () -> accountService.transfer(2L, 1L, "not-owner", 1000L));
        verify(accountRepository, never()).findLockById(any());
        verify(ledgerRepository, never()).save(any(LedgerEntry.class));
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    public void transferZeroOrNegativeAmountThrowsException() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        assertThrows(IllegalArgumentException.class, () -> accountService.transfer(2L, 1L, "owner", 0L));
        assertThrows(IllegalArgumentException.class, () -> accountService.transfer(2L, 1L, "owner", -100L));

        verify(accountRepository, never()).findLockById(any());
        verify(ledgerRepository, never()).save(any(LedgerEntry.class));
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    public void transferCorrectLockOrderTest() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account fromAccount = new Account("owner1");
        fromAccount.deposit(2000L);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(fromAccount));
        when(accountRepository.findLockById(1L)).thenReturn(Optional.of(fromAccount));

        Account toAccount = new Account("owner2");
        when(accountRepository.findById(2L)).thenReturn(Optional.of(toAccount));
        when(accountRepository.findLockById(2L)).thenReturn(Optional.of(toAccount));

        accountService.transfer(2L, 1L, "owner1", 1100L);

        InOrder inOrder = inOrder(accountRepository);
        inOrder.verify(accountRepository).findLockById(1L); // this call must come first
        inOrder.verify(accountRepository).findLockById(2L); // and this one after it

    }

    @Test
    public void transferCorrectLockOrder2Test() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account fromAccount = new Account("owner2");
        fromAccount.deposit(2100L);
        when(accountRepository.findById(2L)).thenReturn(Optional.of(fromAccount));
        when(accountRepository.findLockById(2L)).thenReturn(Optional.of(fromAccount));

        Account toAccount = new Account("owner1");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(toAccount));
        when(accountRepository.findLockById(1L)).thenReturn(Optional.of(toAccount));

        accountService.transfer(1L, 2L, "owner2", 900L);

        InOrder inOrder = inOrder(accountRepository);
        inOrder.verify(accountRepository).findLockById(1L); // this call must come first
        inOrder.verify(accountRepository).findLockById(2L); // and this one after it
    }

    @Test
    public void getAccountReturnsAccountForOwner() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account account = new Account("owner");
        when(accountRepository.findByOwnerIdAndId("owner", 5L)).thenReturn(Optional.of(account));

        Account result = accountService.getAccount("owner", 5L);

        assertSame(account, result);
    }

    @Test
    public void getAccountThrowsWhenNotFound() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        when(accountRepository.findByOwnerIdAndId("owner", 5L)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> accountService.getAccount("owner", 5L));
    }

    @Test
    public void getAccountDoesNotUseLockingLookup() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        Account account = new Account("owner");
        when(accountRepository.findByOwnerIdAndId("owner", 5L)).thenReturn(Optional.of(account));

        accountService.getAccount("owner", 5L);

        verify(accountRepository, never()).findLockByOwnerIdAndId("owner", 5L);
    }

    @Test
    public void getAllEntriesForStrangerThrowsAndNeverReadsLedger() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        when(accountRepository.findByOwnerIdAndId("customer.2", 5L)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class,
                () -> accountService.getAllEntries("customer.2", 5L, 0, 20));
        verify(ledgerRepository, never()).findAllByAccountId(anyLong(), any(Pageable.class));
    }

    @Test
    public void getAllEntriesWithNegativePageThrowsBeforeAnyLookup() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        assertThrows(IllegalArgumentException.class,
                () -> accountService.getAllEntries("owner", 5L, -1, 20));
        verifyNoInteractions(accountRepository, ledgerRepository);
    }

    @Test
    public void getAllEntriesWithZeroOrNegativeSizeThrowsBeforeAnyLookup() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        assertThrows(IllegalArgumentException.class,
                () -> accountService.getAllEntries("owner", 5L, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> accountService.getAllEntries("owner", 5L, 0, -5));
        verifyNoInteractions(accountRepository, ledgerRepository);
    }

    @Test
    public void getAllEntriesCapsSizeAtOneHundred() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        when(accountRepository.findByOwnerIdAndId("owner", 5L)).thenReturn(Optional.of(new Account("owner")));

        accountService.getAllEntries("owner", 5L, 0, 500);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(ledgerRepository).findAllByAccountId(eq(5L), captor.capture());
        assertEquals(100, captor.getValue().getPageSize());
    }

    @Test
    public void getAllEntriesKeepsSizeAndPageWithinCap() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        when(accountRepository.findByOwnerIdAndId("owner", 5L)).thenReturn(Optional.of(new Account("owner")));

        accountService.getAllEntries("owner", 5L, 3, 50);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(ledgerRepository).findAllByAccountId(eq(5L), captor.capture());
        assertEquals(50, captor.getValue().getPageSize());
        assertEquals(3, captor.getValue().getPageNumber());
    }

    @Test
    public void getAllEntriesSortsNewestFirstWithIdTiebreaker() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        when(accountRepository.findByOwnerIdAndId("owner", 5L)).thenReturn(Optional.of(new Account("owner")));

        accountService.getAllEntries("owner", 5L, 0, 20);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(ledgerRepository).findAllByAccountId(eq(5L), captor.capture());
        List<Sort.Order> orders = captor.getValue().getSort().toList();
        assertEquals(2, orders.size());
        assertEquals("createdAt", orders.get(0).getProperty());
        assertEquals(Sort.Direction.DESC, orders.get(0).getDirection());
        assertEquals("id", orders.get(1).getProperty());
        assertEquals(Sort.Direction.DESC, orders.get(1).getDirection());
    }

    @Test
    public void findBalanceMismatchesReturnsWhatTheRepositoryFinds() {
        AccountRepository accountRepository = mock(AccountRepository.class);
        LedgerRepository ledgerRepository = mock(LedgerRepository.class);
        AccountService accountService = new AccountService(accountRepository, ledgerRepository);

        BalanceMismatch mismatch = new BalanceMismatch(9L, 391L, 390L);
        when(accountRepository.findBalanceMismatches()).thenReturn(List.of(mismatch));

        List<BalanceMismatch> result = accountService.findBalanceMismatches();

        assertEquals(1, result.size());
        assertSame(mismatch, result.get(0));
    }
}