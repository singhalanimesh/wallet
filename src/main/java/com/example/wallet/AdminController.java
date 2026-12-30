package com.example.wallet;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdminController {

    private final AccountService accountService;

    public AdminController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/admin/reconciliation")
    public ResponseEntity<List<BalanceMismatch>> reconciliation() {
        return ResponseEntity.ok(accountService.findBalanceMismatches());
    }
}