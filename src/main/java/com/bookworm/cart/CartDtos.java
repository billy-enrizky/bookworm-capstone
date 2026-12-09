package com.bookworm.cart;

import com.bookworm.catalog.CatalogDtos.BookCardView;
import com.bookworm.order.PricingService;

import java.util.List;

public final class CartDtos {
    private CartDtos() {}

    public record CartLineView(BookCardView book, int quantity, int lineTotalCents) {}

    public record CartView(List<CartLineView> lines, int itemCount, PricingService.Quote quote) {}

    public record AddItemRequest(long bookId, int quantity) {}

    public record UpdateItemRequest(int quantity) {}

    public record QuoteRequest(String couponCode, Integer giftPoints) {}
}
