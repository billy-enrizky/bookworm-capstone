package com.bookworm.customer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SessionRepository extends JpaRepository<CustomerSession, String> {
    Optional<CustomerSession> findByTokenHashAndExpiresAtAfter(String tokenHash, Instant now);

    @Modifying
    @Query("delete from CustomerSession s where s.customerId = :customerId")
    void deleteByCustomerId(@Param("customerId") UUID customerId);

    @Modifying
    @Query("delete from CustomerSession s where s.expiresAt < :now")
    int deleteExpired(@Param("now") Instant now);
}
