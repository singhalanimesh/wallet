package com.example.wallet;

import com.example.wallet.exceptions.AccountNotFoundException;
import com.example.wallet.exceptions.InsufficientFundsException;
import com.example.wallet.exceptions.SameAccountException;

import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.UUID;
import java.util.Optional;

@WebMvcTest(AccountController.class)
@Import({ SecurityConfig.class, IdempotencyService.class })
public class AccountControllerTest {

        @Autowired
        private MockMvc mockMvc;

        @MockitoBean
        private AccountService accountService;

        @MockitoBean
        private IdempotencyRepository idempotencyRepository;

        @Test
        public void getAccountReturnsIdAndBalance() throws Exception {
                Account account = new Account("owner");
                ReflectionTestUtils.setField(account, "id", 5L);
                when(accountService.getAccount("owner", 5L)).thenReturn(account);

                mockMvc.perform(get("/accounts/5").param("ownerId", "owner"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.id").value(5))
                                .andExpect(jsonPath("$.balanceCents").value(0));
        }

        @Test
        public void getAccountThatDoesNotExistReturns404() throws Exception {
                when(accountService.getAccount("owner", 5L)).thenThrow(new AccountNotFoundException());

                mockMvc.perform(get("/accounts/5").param("ownerId", "owner"))
                                .andExpect(status().isNotFound())
                                .andExpect(jsonPath("$.error").value("Account not found"));
        }

        @Test
        public void getAccountWithoutOwnerIdReturns400() throws Exception {
                mockMvc.perform(get("/accounts/5"))
                                .andExpect(status().isBadRequest());
        }

        @Test
        public void depositReturns201AndEntry() throws Exception {
                when(idempotencyRepository.findByOwnerIdAndIdempotencyKey("owner", "key-1")).thenReturn(Optional.empty());
                when(accountService.deposit(5L, "owner", 100L))
                                .thenReturn(new LedgerEntry(5L, EntryType.DEPOSIT, 100L, 100L));

                mockMvc.perform(post("/accounts/5/deposits")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":100}"))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.accountId").value(5))
                                .andExpect(jsonPath("$.entryType").value("DEPOSIT"))
                                .andExpect(jsonPath("$.amountCents").value(100))
                                .andExpect(jsonPath("$.balanceAfterCents").value(100));
        }

        @Test
        public void depositReplayReturnsStoredResponseWithoutDepositing() throws Exception {
                IdempotencyRecord stored = new IdempotencyRecord("owner", "key-1",
                                IdempotencyService.hash("DEPOSIT|5|100"), 201,
                                "{\"id\":99,\"accountId\":5,\"entryType\":\"DEPOSIT\",\"amountCents\":100,\"balanceAfterCents\":100}");
                when(idempotencyRepository.findByOwnerIdAndIdempotencyKey("owner", "key-1")).thenReturn(Optional.of(stored));

                mockMvc.perform(post("/accounts/5/deposits")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":100}"))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.id").value(99));

                verify(accountService, never()).deposit(anyLong(), anyString(), anyLong());
        }

        @Test
        public void depositWithSameKeyButDifferentAmountReturns422() throws Exception {
                IdempotencyRecord stored = new IdempotencyRecord("owner", "key-1",
                                IdempotencyService.hash("DEPOSIT|5|100"), 201, "{}");
                when(idempotencyRepository.findByOwnerIdAndIdempotencyKey("owner", "key-1")).thenReturn(Optional.of(stored));

                mockMvc.perform(post("/accounts/5/deposits")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":200}"))
                                .andExpect(status().isUnprocessableContent())
                                .andExpect(jsonPath("$.error").value("Idempotency key was already used for a different request"));

                verify(accountService, never()).deposit(anyLong(), anyString(), anyLong());
        }

        @Test
        public void depositWithoutIdempotencyKeyReturns400() throws Exception {
                mockMvc.perform(post("/accounts/5/deposits")
                                .param("ownerId", "owner")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":100}"))
                                .andExpect(status().isBadRequest());

                verify(accountService, never()).deposit(anyLong(), anyString(), anyLong());
        }

        @Test
        public void depositWithZeroAmountReturns400NamingTheField() throws Exception {
                mockMvc.perform(post("/accounts/5/deposits")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":0}"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.amountCents").exists());

                verify(accountService, never()).deposit(anyLong(), anyString(), anyLong());
        }

        @Test
        public void failedDepositReturns404AndStoresNothing() throws Exception {
                when(idempotencyRepository.findByOwnerIdAndIdempotencyKey("owner", "key-1")).thenReturn(Optional.empty());
                when(accountService.deposit(5L, "owner", 100L)).thenThrow(new AccountNotFoundException());

                mockMvc.perform(post("/accounts/5/deposits")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":100}"))
                                .andExpect(status().isNotFound())
                                .andExpect(jsonPath("$.error").value("Account not found"));

                verify(idempotencyRepository, never()).saveAndFlush(any(IdempotencyRecord.class));
        }

        @Test
        public void withdrawalReturns201WithNegativeAmount() throws Exception {
                when(accountService.withdrawal(5L, "owner", 100L))
                                .thenReturn(new LedgerEntry(5L, EntryType.WITHDRAWAL, -100L, 400L));

                mockMvc.perform(post("/accounts/5/withdrawals")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":100}"))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.entryType").value("WITHDRAWAL"))
                                .andExpect(jsonPath("$.amountCents").value(-100))
                                .andExpect(jsonPath("$.balanceAfterCents").value(400));
        }

        @Test
        public void withdrawalWithInsufficientFundsReturns422AndStoresNothing() throws Exception {
                when(accountService.withdrawal(5L, "owner", 100L)).thenThrow(new InsufficientFundsException());

                mockMvc.perform(post("/accounts/5/withdrawals")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":100}"))
                                .andExpect(status().isUnprocessableContent())
                                .andExpect(jsonPath("$.error").value("Insufficient funds for the requested operation."));

                verify(idempotencyRepository, never()).saveAndFlush(any(IdempotencyRecord.class));
        }

        @Test
        public void keyUsedForDepositCannotBeReusedForWithdrawal() throws Exception {
                IdempotencyRecord stored = new IdempotencyRecord("owner", "key-1",
                                IdempotencyService.hash("DEPOSIT|5|100"), 201, "{}");
                when(idempotencyRepository.findByOwnerIdAndIdempotencyKey("owner", "key-1")).thenReturn(Optional.of(stored));

                mockMvc.perform(post("/accounts/5/withdrawals")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":100}"))
                                .andExpect(status().isUnprocessableContent());

                verify(accountService, never()).withdrawal(anyLong(), anyString(), anyLong());
        }

        @Test
        public void withdrawalWithNegativeAmountReturns400() throws Exception {
                mockMvc.perform(post("/accounts/5/withdrawals")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":-5}"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.amountCents").exists());

                verify(accountService, never()).withdrawal(anyLong(), anyString(), anyLong());
        }

        @Test
        public void transferReturns201WithOutgoingEntryAndTransferId() throws Exception {
                UUID transferId = UUID.randomUUID();
                LedgerEntry in = new LedgerEntry(6L, EntryType.TRANSFER_IN, 50L, transferId, 50L);
                LedgerEntry out = new LedgerEntry(5L, EntryType.TRANSFER_OUT, -50L, transferId, 450L);
                when(accountService.transfer(6L, 5L, "owner", 50L)).thenReturn(List.of(in, out));

                mockMvc.perform(post("/accounts/5/transfers")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":50,\"toAccountId\":6}"))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.accountId").value(5))
                                .andExpect(jsonPath("$.entryType").value("TRANSFER_OUT"))
                                .andExpect(jsonPath("$.amountCents").value(-50))
                                .andExpect(jsonPath("$.balanceAfterCents").value(450))
                                .andExpect(jsonPath("$.transferId").value(transferId.toString()));
        }

        @Test
        public void transferToSameAccountReturns400() throws Exception {
                when(accountService.transfer(5L, 5L, "owner", 50L)).thenThrow(new SameAccountException());

                mockMvc.perform(post("/accounts/5/transfers")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":50,\"toAccountId\":5}"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.error").value("Cannot transfer to the same account"));
        }

        @Test
        public void transferKeyCannotBeReusedForDifferentDestination() throws Exception {
                IdempotencyRecord stored = new IdempotencyRecord("owner", "key-1",
                                IdempotencyService.hash("TRANSFER|5|6|50"), 201, "{}");
                when(idempotencyRepository.findByOwnerIdAndIdempotencyKey("owner", "key-1")).thenReturn(Optional.of(stored));

                mockMvc.perform(post("/accounts/5/transfers")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":50,\"toAccountId\":7}"))
                                .andExpect(status().isUnprocessableContent());

                verify(accountService, never()).transfer(anyLong(), anyLong(), anyString(), anyLong());
        }

        @Test
        public void transferWithoutDestinationReturns400() throws Exception {
                mockMvc.perform(post("/accounts/5/transfers")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":50}"))
                                .andExpect(status().isBadRequest());

                verify(accountService, never()).transfer(anyLong(), anyLong(), anyString(), anyLong());
        }

        @Test
        public void missingHeaderErrorUsesErrorFormat() throws Exception {
                mockMvc.perform(post("/accounts/5/deposits")
                                .param("ownerId", "owner")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"amountCents\":100}"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.error").isString())
                                .andExpect(jsonPath("$.detail").doesNotExist());
        }

        @Test
        public void malformedJsonErrorUsesErrorFormat() throws Exception {
                mockMvc.perform(post("/accounts/5/deposits")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{not json"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.error").isString())
                                .andExpect(jsonPath("$.detail").doesNotExist());
        }

        @Test
        public void missingOwnerIdErrorUsesErrorFormat() throws Exception {
                mockMvc.perform(get("/accounts/5"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.error").isString())
                                .andExpect(jsonPath("$.detail").doesNotExist());
        }

        @Test
        public void getAllAccountsReturnsOwnersAccounts() throws Exception {
                Account first = new Account("owner");
                ReflectionTestUtils.setField(first, "id", 5L);
                Account second = new Account("owner");
                ReflectionTestUtils.setField(second, "id", 6L);
                ReflectionTestUtils.setField(second, "balanceCents", 300L);
                when(accountService.getAllAccountsByOwnerId("owner")).thenReturn(List.of(first, second));

                mockMvc.perform(get("/accounts").param("ownerId", "owner"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(2))
                                .andExpect(jsonPath("$[0].id").value(5))
                                .andExpect(jsonPath("$[1].id").value(6))
                                .andExpect(jsonPath("$[1].balanceCents").value(300));
        }

        @Test
        public void getAllAccountsForOwnerWithNoneReturnsEmptyList() throws Exception {
                when(accountService.getAllAccountsByOwnerId("nobody")).thenReturn(List.of());

                mockMvc.perform(get("/accounts").param("ownerId", "nobody"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(0));
        }

        @Test
        public void entriesUseDefaultPagingWhenNoParametersGiven() throws Exception {
                LedgerEntry first = new LedgerEntry(5L, EntryType.DEPOSIT, 100L, 100L);
                LedgerEntry second = new LedgerEntry(5L, EntryType.DEPOSIT, 100L, 200L);
                when(accountService.getAllEntries("owner", 5L, 0, 20))
                                .thenReturn(new PageImpl<>(List.of(second, first), PageRequest.of(0, 20), 2));

                mockMvc.perform(get("/accounts/5/entries").param("ownerId", "owner"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.entries.length()").value(2))
                                .andExpect(jsonPath("$.entries[0].balanceAfterCents").value(200))
                                .andExpect(jsonPath("$.entries[0].createdAt").exists())
                                .andExpect(jsonPath("$.page").value(0))
                                .andExpect(jsonPath("$.size").value(20))
                                .andExpect(jsonPath("$.totalElements").value(2))
                                .andExpect(jsonPath("$.totalPages").value(1));

                verify(accountService).getAllEntries("owner", 5L, 0, 20);
        }

        @Test
        public void entriesPassExplicitPageAndSizeThrough() throws Exception {
                when(accountService.getAllEntries("owner", 5L, 1, 5))
                                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(1, 5), 6));

                mockMvc.perform(get("/accounts/5/entries")
                                .param("ownerId", "owner").param("page", "1").param("size", "5"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.page").value(1))
                                .andExpect(jsonPath("$.size").value(5))
                                .andExpect(jsonPath("$.totalElements").value(6))
                                .andExpect(jsonPath("$.totalPages").value(2));
        }

        @Test
        public void entriesWithNonNumericPageReturns400() throws Exception {
                mockMvc.perform(get("/accounts/5/entries")
                                .param("ownerId", "owner").param("page", "abc"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.error").isString());

                verify(accountService, never()).getAllEntries(anyString(), anyLong(), org.mockito.ArgumentMatchers.anyInt(),
                                org.mockito.ArgumentMatchers.anyInt());
        }

        @Test
        public void entriesWithRejectedPageReturns400WithMessage() throws Exception {
                when(accountService.getAllEntries("owner", 5L, -1, 20))
                                .thenThrow(new IllegalArgumentException("Page must not be negative"));

                mockMvc.perform(get("/accounts/5/entries")
                                .param("ownerId", "owner").param("page", "-1"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.error").value("Page must not be negative"));
        }

        @Test
        public void entriesForStrangerReturns404() throws Exception {
                when(accountService.getAllEntries("stranger", 5L, 0, 20)).thenThrow(new AccountNotFoundException());

                mockMvc.perform(get("/accounts/5/entries").param("ownerId", "stranger"))
                                .andExpect(status().isNotFound())
                                .andExpect(jsonPath("$.error").value("Account not found"));
        }

        @Test
        public void createAccountReturns201WithIdAndBalance() throws Exception {
                Account account = new Account("owner");
                ReflectionTestUtils.setField(account, "id", 5L);
                when(idempotencyRepository.findByOwnerIdAndIdempotencyKey("owner", "key-1"))
                                .thenReturn(Optional.empty());
                when(accountService.createAccount("owner")).thenReturn(account);

                mockMvc.perform(post("/accounts")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1"))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.id").value(5))
                                .andExpect(jsonPath("$.balanceCents").value(0));
        }

        @Test
        public void createAccountReplayReturnsStoredResponseWithoutCreating() throws Exception {
                IdempotencyRecord stored = new IdempotencyRecord("owner", "key-1",
                                IdempotencyService.hash("CREATE_ACCOUNT|owner"), 201,
                                "{\"id\":99,\"balanceCents\":0}");
                when(idempotencyRepository.findByOwnerIdAndIdempotencyKey("owner", "key-1"))
                                .thenReturn(Optional.of(stored));

                mockMvc.perform(post("/accounts")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1"))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.id").value(99));

                verify(accountService, never()).createAccount(anyString());
        }

        @Test
        public void keyUsedForDepositCannotBeReusedForCreateAccount() throws Exception {
                IdempotencyRecord stored = new IdempotencyRecord("owner", "key-1",
                                IdempotencyService.hash("DEPOSIT|5|100"), 201, "{}");
                when(idempotencyRepository.findByOwnerIdAndIdempotencyKey("owner", "key-1"))
                                .thenReturn(Optional.of(stored));

                mockMvc.perform(post("/accounts")
                                .param("ownerId", "owner")
                                .header("Idempotency-Key", "key-1"))
                                .andExpect(status().isUnprocessableContent())
                                .andExpect(jsonPath("$.error")
                                                .value("Idempotency key was already used for a different request"));

                verify(accountService, never()).createAccount(anyString());
        }

        @Test
        public void createAccountWithoutIdempotencyKeyReturns400() throws Exception {
                mockMvc.perform(post("/accounts")
                                .param("ownerId", "owner"))
                                .andExpect(status().isBadRequest());

                verify(accountService, never()).createAccount(anyString());
        }
}