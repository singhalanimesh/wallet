package com.example.wallet;

public record BalanceMismatch(long accountId, long balanceCents, long ledgerSumCents) {}