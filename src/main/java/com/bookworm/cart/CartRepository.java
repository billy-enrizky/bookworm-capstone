package com.bookworm.cart;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CartRepository extends JpaRepository<CartItem, Long> {
    @Query("select ci from CartItem ci join fetch ci.book b join fetch b.author where ci.customer.id = :customerId order by ci.addedAt asc")
    List<CartItem> findDetailedByCustomer(@Param("customerId") UUID customerId);

    Optional<CartItem> findByCustomerIdAndBookId(UUID customerId, Long bookId);

    @Query("select coalesce(sum(ci.quantity), 0) from CartItem ci where ci.customer.id = :customerId")
    int sumQuantity(@Param("customerId") UUID customerId);

    @Modifying
    @Query("delete from CartItem ci where ci.customer.id = :customerId and ci.book.id in :bookIds")
    void deleteByCustomerAndBookIds(@Param("customerId") UUID customerId, @Param("bookIds") List<Long> bookIds);

    @Modifying
    @Query("delete from CartItem ci where ci.customer.id = :customerId")
    void deleteByCustomer(@Param("customerId") UUID customerId);
}
