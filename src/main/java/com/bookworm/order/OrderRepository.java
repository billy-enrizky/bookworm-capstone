package com.bookworm.order;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") UUID id);

    @EntityGraph(attributePaths = {"items"})
    @Query("select o from Order o where o.customerId = :customerId order by o.createdAt desc")
    List<Order> findForCustomer(@Param("customerId") UUID customerId);

    @EntityGraph(attributePaths = {"items"})
    @Query("select o from Order o where o.id = :id and o.customerId = :customerId")
    Optional<Order> findForCustomerById(@Param("id") UUID id, @Param("customerId") UUID customerId);

    @EntityGraph(attributePaths = {"items"})
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findDetailed(@Param("id") UUID id);

    List<Order> findByStatusAndExpiresAtBefore(OrderStatus status, Instant cutoff);

    long countByStatus(OrderStatus status);

    @EntityGraph(attributePaths = {"items"})
    List<Order> findByCustomerIdAndStatusOrderByCreatedAtAsc(UUID customerId, OrderStatus status);

    boolean existsByOrderNumber(String orderNumber);
}
