-- Book Worm schema. Money is stored in integer cents. Timestamps are UTC.

CREATE TABLE customers (
    id                   UUID PRIMARY KEY,
    email                VARCHAR(255) NOT NULL,
    password_hash        VARCHAR(100),
    display_name         VARCHAR(120) NOT NULL,
    guest                BOOLEAN NOT NULL DEFAULT TRUE,
    gift_points          INTEGER NOT NULL DEFAULT 0 CHECK (gift_points >= 0),
    gift_points_reserved INTEGER NOT NULL DEFAULT 0 CHECK (gift_points_reserved >= 0),
    wallet_cents         BIGINT NOT NULL DEFAULT 0 CHECK (wallet_cents >= 0),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT customers_points_sane CHECK (gift_points_reserved <= gift_points)
);
CREATE UNIQUE INDEX customers_email_lower_uidx ON customers (lower(email));

CREATE TABLE sessions (
    token_hash   VARCHAR(64) PRIMARY KEY,
    customer_id  UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at   TIMESTAMPTZ NOT NULL
);
CREATE INDEX sessions_customer_idx ON sessions (customer_id);
CREATE INDEX sessions_expiry_idx ON sessions (expires_at);

CREATE TABLE categories (
    id       BIGSERIAL PRIMARY KEY,
    slug     VARCHAR(60) NOT NULL UNIQUE,
    name     VARCHAR(80) NOT NULL,
    position INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE authors (
    id         BIGSERIAL PRIMARY KEY,
    name       VARCHAR(120) NOT NULL,
    bio        TEXT NOT NULL,
    photo_tone VARCHAR(7) NOT NULL DEFAULT '#0f62fe'
);

CREATE TABLE books (
    id                BIGSERIAL PRIMARY KEY,
    slug              VARCHAR(140) NOT NULL UNIQUE,
    title             VARCHAR(200) NOT NULL,
    subtitle          VARCHAR(200),
    author_id         BIGINT NOT NULL REFERENCES authors(id),
    category_id       BIGINT NOT NULL REFERENCES categories(id),
    description       TEXT NOT NULL,
    blurb             TEXT NOT NULL,
    language          VARCHAR(40) NOT NULL,
    format            VARCHAR(20) NOT NULL,
    price_cents       INTEGER NOT NULL CHECK (price_cents > 0),
    list_price_cents  INTEGER NOT NULL CHECK (list_price_cents >= price_cents),
    stock_on_hand     INTEGER NOT NULL CHECK (stock_on_hand >= 0),
    stock_reserved    INTEGER NOT NULL DEFAULT 0 CHECK (stock_reserved >= 0),
    rating            NUMERIC(2,1) NOT NULL DEFAULT 0 CHECK (rating >= 0 AND rating <= 5),
    rating_count      INTEGER NOT NULL DEFAULT 0,
    sales_count       INTEGER NOT NULL DEFAULT 0,
    publisher         VARCHAR(120) NOT NULL,
    isbn              VARCHAR(20) NOT NULL,
    published_on      DATE NOT NULL,
    cover_bg          VARCHAR(7) NOT NULL,
    cover_fg          VARCHAR(7) NOT NULL,
    cover_accent      VARCHAR(7) NOT NULL,
    bestseller        BOOLEAN NOT NULL DEFAULT FALSE,
    new_launch        BOOLEAN NOT NULL DEFAULT FALSE,
    featured          BOOLEAN NOT NULL DEFAULT FALSE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT books_reserved_le_hand CHECK (stock_reserved <= stock_on_hand)
);
CREATE INDEX books_category_idx ON books (category_id);
CREATE INDEX books_author_idx ON books (author_id);
CREATE INDEX books_price_idx ON books (price_cents);

CREATE TABLE book_tags (
    book_id BIGINT NOT NULL REFERENCES books(id) ON DELETE CASCADE,
    tag     VARCHAR(40) NOT NULL,
    PRIMARY KEY (book_id, tag)
);

CREATE TABLE wishlist_items (
    id          BIGSERIAL PRIMARY KEY,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    book_id     BIGINT NOT NULL REFERENCES books(id) ON DELETE CASCADE,
    added_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (customer_id, book_id)
);

CREATE TABLE cart_items (
    id          BIGSERIAL PRIMARY KEY,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    book_id     BIGINT NOT NULL REFERENCES books(id) ON DELETE CASCADE,
    quantity    INTEGER NOT NULL CHECK (quantity > 0 AND quantity <= 10),
    added_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (customer_id, book_id)
);

CREATE TABLE coupons (
    code                VARCHAR(30) PRIMARY KEY,
    kind                VARCHAR(10) NOT NULL CHECK (kind IN ('PERCENT','FIXED')),
    value               INTEGER NOT NULL CHECK (value > 0),
    min_subtotal_cents  INTEGER NOT NULL DEFAULT 0,
    max_discount_cents  INTEGER,
    active              BOOLEAN NOT NULL DEFAULT TRUE,
    description         VARCHAR(200) NOT NULL
);

CREATE TABLE orders (
    id                     UUID PRIMARY KEY,
    order_number           VARCHAR(24) NOT NULL UNIQUE,
    customer_id            UUID NOT NULL REFERENCES customers(id),
    status                 VARCHAR(30) NOT NULL,
    subtotal_cents         INTEGER NOT NULL CHECK (subtotal_cents >= 0),
    coupon_code            VARCHAR(30),
    coupon_discount_cents  INTEGER NOT NULL DEFAULT 0 CHECK (coupon_discount_cents >= 0),
    points_discount_cents  INTEGER NOT NULL DEFAULT 0 CHECK (points_discount_cents >= 0),
    tax_cents              INTEGER NOT NULL CHECK (tax_cents >= 0),
    delivery_cents         INTEGER NOT NULL CHECK (delivery_cents >= 0),
    total_cents            INTEGER NOT NULL CHECK (total_cents >= 0),
    gift_points_used       INTEGER NOT NULL DEFAULT 0 CHECK (gift_points_used >= 0),
    email                  VARCHAR(255) NOT NULL,
    ship_first_name        VARCHAR(80) NOT NULL,
    ship_last_name         VARCHAR(80) NOT NULL,
    ship_address1          VARCHAR(200) NOT NULL,
    ship_address2          VARCHAR(200),
    ship_city              VARCHAR(100) NOT NULL,
    ship_region            VARCHAR(100) NOT NULL,
    ship_postal_code       VARCHAR(20) NOT NULL,
    ship_country           VARCHAR(80) NOT NULL,
    ship_phone             VARCHAR(30) NOT NULL,
    payment_method         VARCHAR(20),
    payment_reference      VARCHAR(60),
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at             TIMESTAMPTZ NOT NULL,
    paid_at                TIMESTAMPTZ,
    version                BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX orders_customer_idx ON orders (customer_id, created_at DESC);
CREATE INDEX orders_status_expiry_idx ON orders (status, expires_at);

CREATE TABLE order_items (
    id               BIGSERIAL PRIMARY KEY,
    order_id         UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    book_id          BIGINT NOT NULL REFERENCES books(id),
    book_slug        VARCHAR(140) NOT NULL,
    title            VARCHAR(200) NOT NULL,
    author_name      VARCHAR(120) NOT NULL,
    format           VARCHAR(20) NOT NULL,
    unit_price_cents INTEGER NOT NULL CHECK (unit_price_cents > 0),
    quantity         INTEGER NOT NULL CHECK (quantity > 0),
    cover_bg         VARCHAR(7) NOT NULL,
    cover_fg         VARCHAR(7) NOT NULL,
    cover_accent     VARCHAR(7) NOT NULL
);
CREATE INDEX order_items_order_idx ON order_items (order_id);

CREATE TABLE order_events (
    id          BIGSERIAL PRIMARY KEY,
    order_id    UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    from_status VARCHAR(30),
    to_status   VARCHAR(30) NOT NULL,
    reason      VARCHAR(200) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX order_events_order_idx ON order_events (order_id, created_at);

CREATE TABLE payments (
    id              UUID PRIMARY KEY,
    order_id        UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    idempotency_key VARCHAR(80) NOT NULL,
    method          VARCHAR(20) NOT NULL,
    status          VARCHAR(20) NOT NULL,
    amount_cents    INTEGER NOT NULL CHECK (amount_cents > 0),
    reference       VARCHAR(60),
    card_last4      VARCHAR(4),
    failure_code    VARCHAR(40),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at    TIMESTAMPTZ,
    UNIQUE (order_id, idempotency_key)
);
CREATE INDEX payments_order_idx ON payments (order_id);
CREATE INDEX payments_status_idx ON payments (status);

CREATE TABLE inventory_ledger (
    id              BIGSERIAL PRIMARY KEY,
    book_id         BIGINT NOT NULL REFERENCES books(id),
    delta_on_hand   INTEGER NOT NULL,
    delta_reserved  INTEGER NOT NULL,
    reason          VARCHAR(30) NOT NULL,
    order_id        UUID REFERENCES orders(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX inventory_ledger_book_idx ON inventory_ledger (book_id, id);

CREATE TABLE reviews (
    id          BIGSERIAL PRIMARY KEY,
    book_id     BIGINT NOT NULL REFERENCES books(id) ON DELETE CASCADE,
    customer_id UUID NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    rating      INTEGER NOT NULL CHECK (rating BETWEEN 1 AND 5),
    body        VARCHAR(1000) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (book_id, customer_id)
);
CREATE INDEX reviews_book_idx ON reviews (book_id, created_at DESC);

-- The seed ledger row makes this conservation statement true from the first row:
-- stock_on_hand = stock_on_hand_at_seed + sum(delta_on_hand).
