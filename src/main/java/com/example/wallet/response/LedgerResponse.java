package com.example.wallet.response;

import java.time.Instant;
import java.util.UUID;

import com.example.wallet.EntryType;

public record LedgerResponse(Long id, long accountId, EntryType entryType, long amountCents, long balanceAfterCents, UUID transferId, Instant createdAt) {
}