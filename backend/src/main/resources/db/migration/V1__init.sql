-- Core schema. Money is stored in paise as BIGINT, never as a floating-point type.
-- Statuses are VARCHAR + CHECK rather than a Postgres ENUM: adding a value later is a plain constraint change.

CREATE TABLE users (
    id            UUID PRIMARY KEY,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL CHECK (role IN ('USER', 'ADMIN')),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE products (
    id          UUID PRIMARY KEY,
    name        VARCHAR(200) NOT NULL,
    description TEXT,
    image_url   VARCHAR(2048),
    price_paise BIGINT       NOT NULL CHECK (price_paise > 0),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE sales (
    id             UUID PRIMARY KEY,
    product_id     UUID        NOT NULL REFERENCES products (id),
    total_stock    INT         NOT NULL CHECK (total_stock > 0),
    per_user_limit INT         NOT NULL CHECK (per_user_limit > 0),
    starts_at      TIMESTAMPTZ NOT NULL,
    ends_at        TIMESTAMPTZ NOT NULL,
    status         VARCHAR(20) NOT NULL CHECK (status IN ('SCHEDULED', 'LIVE', 'ENDED')),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (ends_at > starts_at)
);

CREATE TABLE orders (
    id             UUID PRIMARY KEY,
    -- UNIQUE makes order creation idempotent: a redelivered Kafka message cannot create a second order.
    reservation_id UUID        NOT NULL UNIQUE,
    sale_id        UUID        NOT NULL REFERENCES sales (id),
    user_id        UUID        NOT NULL REFERENCES users (id),
    quantity       INT         NOT NULL CHECK (quantity > 0),
    amount_paise   BIGINT      NOT NULL CHECK (amount_paise > 0),
    status         VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'PAID', 'EXPIRED', 'CANCELLED')),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Optimistic lock: stops a payment and the expiry job from both updating the same order.
    version        INT         NOT NULL DEFAULT 0
);

-- The expiry job looks up PENDING_PAYMENT orders older than a cutoff.
CREATE INDEX idx_orders_status_created_at ON orders (status, created_at);
-- Reconciliation counts orders per sale.
CREATE INDEX idx_orders_sale_id ON orders (sale_id);

CREATE TABLE payments (
    id              UUID PRIMARY KEY,
    -- One payment per order, and one per idempotency key: the database itself rejects a double charge.
    order_id        UUID         NOT NULL UNIQUE REFERENCES orders (id),
    idempotency_key VARCHAR(100) NOT NULL UNIQUE,
    status          VARCHAR(20)  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE outbox_events (
    id             UUID PRIMARY KEY,
    aggregate_type VARCHAR(50)  NOT NULL,
    aggregate_id   UUID         NOT NULL,
    event_type     VARCHAR(100) NOT NULL,
    payload        JSONB        NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ,
    attempts       INT          NOT NULL DEFAULT 0
);

-- Partial index: it holds only unpublished rows, so the relay's poll stays fast as the table grows.
CREATE INDEX idx_outbox_unpublished ON outbox_events (created_at) WHERE published_at IS NULL;
