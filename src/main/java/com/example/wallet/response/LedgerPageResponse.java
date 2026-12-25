package com.example.wallet.response;

import java.util.List;

public record LedgerPageResponse(List<LedgerResponse> entries, int page, int size, long totalElements, int totalPages) {}
