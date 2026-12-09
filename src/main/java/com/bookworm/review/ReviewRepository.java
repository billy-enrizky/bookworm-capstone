package com.bookworm.review;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReviewRepository extends JpaRepository<Review, Long> {
    @Query("select r from Review r join fetch r.customer where r.book.id = :bookId order by r.createdAt desc")
    List<Review> findDetailedByBook(@Param("bookId") Long bookId);

    Optional<Review> findByBookIdAndCustomerId(Long bookId, UUID customerId);

    @Query("select coalesce(avg(r.rating), 0) from Review r where r.book.id = :bookId")
    Double averageRating(@Param("bookId") Long bookId);

    @Query("select count(r) from Review r where r.book.id = :bookId")
    long countForBook(@Param("bookId") Long bookId);
}
