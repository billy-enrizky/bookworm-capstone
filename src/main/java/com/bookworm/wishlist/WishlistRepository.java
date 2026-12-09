package com.bookworm.wishlist;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WishlistRepository extends JpaRepository<WishlistItem, Long> {
    @Query("select w from WishlistItem w join fetch w.book b join fetch b.author where w.customer.id = :customerId order by w.addedAt desc")
    List<WishlistItem> findDetailedByCustomer(@Param("customerId") UUID customerId);

    Optional<WishlistItem> findByCustomerIdAndBookId(UUID customerId, Long bookId);

    boolean existsByCustomerIdAndBookId(UUID customerId, Long bookId);

    int countByCustomerId(UUID customerId);
}
