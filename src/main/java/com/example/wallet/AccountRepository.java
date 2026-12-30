package com.example.wallet;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

@Repository
public interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByOwnerIdAndId(String ownerId, Long id);

    List<Account> findAllByOwnerId(String ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Account> findLockByOwnerIdAndId(String ownerId, Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Account> findLockById(Long id);

    @Query("""
            select new com.example.wallet.BalanceMismatch(a.id, a.balanceCents, coalesce(sum(l.amountCents), 0L))
            from Account a
            left join LedgerEntry l on l.accountId = a.id
            group by a.id, a.balanceCents
            having a.balanceCents <> coalesce(sum(l.amountCents), 0L)
            """)
    List<BalanceMismatch> findBalanceMismatches();
}
