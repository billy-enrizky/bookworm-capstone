package com.bookworm.order;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class MaintenanceScheduler {
    private final OrderService orders;

    public MaintenanceScheduler(OrderService orders) {
        this.orders = orders;
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 15_000)
    public void expireReservations() {
        orders.expireDueOrders();
    }
}
