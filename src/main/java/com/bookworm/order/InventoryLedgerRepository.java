package com.bookworm.order;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryLedgerRepository extends JpaRepository<InventoryLedger, Long> {
    @Query("select coalesce(sum(l.deltaOnHand), 0) from InventoryLedger l where l.bookId = :bookId")
    long sumOnHand(@Param("bookId") Long bookId);

    @Query("select coalesce(sum(l.deltaReserved), 0) from InventoryLedger l where l.bookId = :bookId")
    long sumReserved(@Param("bookId") Long bookId);
}
