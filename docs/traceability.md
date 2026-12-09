# Wireframe to code traceability

The source is the six wireframe images in the capstone PPTX (saved under
`local_docs/source/pptx/ppt/media/`). No cell in this matrix is empty.

| Wireframe control | Endpoint | Table | Test | Browser step |
| --- | --- | --- | --- | --- |
| Category rail, 16 categories | `GET /api/catalog/home`, `GET /api/catalog/categories` | `categories`, `books` | `CatalogApiTest.homeReturnsTheShelfInThreeSections` | `[data-action=category]` |
| Search, language, format, price, sort | `GET /api/catalog/books` | `books`, `book_tags` | `CatalogApiTest.searchFindsATitleAndAFiltersCategory`, `sortsByPriceAndValidatesTheRange` | `#search`, `#language`, `#format`, `#price`, `#sort` |
| Recommended for You | `GET /api/catalog/home` | `orders`, `order_items`, `books` | `CatalogApiTest.homeForANewAccountFallsBackToFeaturedBooks` | `#/` first section |
| Bestsellers and New Launches | `GET /api/catalog/home` | `books` | `CatalogApiTest.homeReturnsTheShelfInThreeSections` | `#/` second and third sections |
| Book cover and details | `GET /api/catalog/books/{slug}`, `GET /api/catalog/books/{id}/cover.svg` | `books`, `authors` | `CatalogApiTest.detailCarriesReviewsAndWriterFacts` | `#/book/the-art-of-focus` |
| Related Reads | `GET /api/catalog/books/{slug}/related` | `books` | `CatalogApiTest.detailCarriesReviewsAndWriterFacts` | related sidebar |
| Reviews and star input | `GET` and `POST /api/catalog/books/{slug}/reviews` | `reviews`, `books.rating` | `ReviewWishlistApiTest.aReaderCanWriteOneReviewAndTheAggregateChanges` | `#review-form` |
| Add to wishlist | `POST` and `DELETE /api/wishlist/{bookId}` | `wishlist_items` | `ReviewWishlistApiTest.wishlistAddIsIdempotentAndRemoveClearsTheBook` | `[data-action=wishlist]` |
| Add to cart and quantity | `POST /api/cart/items`, `PATCH /api/cart/items/{bookId}` | `cart_items` | `CheckoutApiTest.buysABookWithCouponAndPoints...` | `[data-action=add]`, `[data-action=qty]` |
| Coupon | `POST /api/cart/quote` | `coupons` | `PricingServiceTest.appliesCouponPointsDeliveryAndTaxInTheDocumentedOrder`, `CheckoutApiTest` | `#coupon`, `[data-action=apply-offer]` |
| Gift points | `POST /api/cart/quote`, `POST /api/orders` | `customers.gift_points*`, `orders.gift_points_used` | `PricingServiceTest.pointsAreCapped...`, `CheckoutApiTest.aDeclinedCard...` | `#points` |
| Address form | `POST /api/orders` | `orders` | `CheckoutApiTest` | `#ship-*` |
| Delivery, tax and total | `POST /api/cart/quote`, `POST /api/orders` | `orders` | `PricingServiceTest`, `CheckoutApiTest` | order summary |
| Credit card, debit card, UPI, wallet | `POST /api/orders/{orderId}/payments` | `payments`, `customers.wallet_cents` | `CheckoutApiTest.buysABook...`, `walletPaymentDebitsExactlyOnce`, `SimulatedGatewayTest` | `#pay-tabs`, `#cc-*`, `#upi-id` |
| Decline and retry | `POST /api/orders/{orderId}/payments` | `payments` | `CheckoutApiTest.aDeclinedCardKeepsTheReservation...` | decline card |
| Purchase confirmation | `GET /api/orders/{id}` | `orders`, `order_items` | `CheckoutApiTest` | `.confirm-dialog` |
| My Orders and Buy again | `GET /api/orders`, `POST /api/orders/{id}/buy-again` | `orders`, `order_items`, `cart_items` | `CheckoutApiTest.anotherCustomerCannotReadOrPayTheOrder` | `#/orders`, `[data-action=buy-again]` |
| Cancel order | `POST /api/orders/{id}/cancel` | `orders`, `inventory_ledger` | `CheckoutApiTest.aDeclinedCard...` | two-step cancel |
| Login and register | `POST /api/session/login`, `POST /api/session/register` | `customers`, `sessions` | `SessionApiTest` | `#login-form`, `#register-form` |
| Role and entitlement scope | Every protected endpoint | `sessions`, `customers` | `SessionApiTest`, `CheckoutApiTest.anotherCustomer...` | 404 for another account |
