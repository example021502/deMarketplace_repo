-- =====================================================================
-- deMarket - initial schema (PostgreSQL 13+)
-- Lookup tables use BIGSERIAL ids, transactional entities use UUIDs.
-- =====================================================================
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- ---------------------------------------------------------------------
-- Geography & currency
-- ---------------------------------------------------------------------
CREATE TABLE currencies (
    id              BIGSERIAL PRIMARY KEY,
    currency_code   VARCHAR(3)   NOT NULL UNIQUE,
    currency_name   VARCHAR(100) NOT NULL,
    currency_symbol VARCHAR(10)  NOT NULL,
    decimal_places  INTEGER      NOT NULL DEFAULT 2 CHECK (decimal_places BETWEEN 0 AND 4)
);

CREATE TABLE countries (
    id                  BIGSERIAL PRIMARY KEY,
    country_code        VARCHAR(2)   NOT NULL UNIQUE,
    country_name        VARCHAR(100) NOT NULL,
    default_currency_id BIGINT       NOT NULL REFERENCES currencies (id),
    phone_country_code  VARCHAR(8)   NOT NULL,
    default_language    VARCHAR(8)   NOT NULL DEFAULT 'en',
    is_active           BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE regions (
    id          BIGSERIAL PRIMARY KEY,
    country_id  BIGINT       NOT NULL REFERENCES countries (id),
    region_name VARCHAR(100) NOT NULL,
    UNIQUE (country_id, region_name)
);

CREATE TABLE cities (
    id        BIGSERIAL PRIMARY KEY,
    region_id BIGINT           NOT NULL REFERENCES regions (id),
    city_name VARCHAR(100)     NOT NULL,
    latitude  DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    UNIQUE (region_id, city_name)
);
CREATE INDEX ix_cities_region ON cities (region_id);

CREATE TABLE locations (
    id        BIGSERIAL PRIMARY KEY,
    city_id   BIGINT           NOT NULL REFERENCES cities (id),
    area_name VARCHAR(120)     NOT NULL,
    latitude  DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    UNIQUE (city_id, area_name)
);
CREATE INDEX ix_locations_city ON locations (city_id);

-- ---------------------------------------------------------------------
-- Users, roles, businesses
-- ---------------------------------------------------------------------
CREATE TABLE roles (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(30)  NOT NULL UNIQUE,
    description VARCHAR(200)
);

CREATE TABLE users (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email                 VARCHAR(255),
    phone_number          VARCHAR(20),
    password_hash         VARCHAR(100) NOT NULL,
    account_type          VARCHAR(20)  NOT NULL CHECK (account_type IN ('INDIVIDUAL', 'BUSINESS')),
    account_status        VARCHAR(30)  NOT NULL CHECK (account_status IN ('PENDING_VERIFICATION', 'ACTIVE', 'SUSPENDED', 'DEACTIVATED')),
    email_verified        BOOLEAN      NOT NULL DEFAULT FALSE,
    phone_verified        BOOLEAN      NOT NULL DEFAULT FALSE,
    failed_login_attempts INTEGER      NOT NULL DEFAULT 0,
    locked_until          TIMESTAMPTZ,
    last_login_at         TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at            TIMESTAMPTZ,
    CONSTRAINT ck_users_contact CHECK (email IS NOT NULL OR phone_number IS NOT NULL)
);
CREATE UNIQUE INDEX ux_users_email ON users (lower(email)) WHERE email IS NOT NULL;
CREATE UNIQUE INDEX ux_users_phone ON users (phone_number) WHERE phone_number IS NOT NULL;
CREATE INDEX ix_users_status ON users (account_status);

CREATE TABLE user_profiles (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID         NOT NULL UNIQUE REFERENCES users (id) ON DELETE CASCADE,
    first_name        VARCHAR(80)  NOT NULL,
    last_name         VARCHAR(80)  NOT NULL,
    display_name      VARCHAR(100) NOT NULL,
    profile_image_url VARCHAR(500),
    bio               VARCHAR(500),
    country_id        BIGINT REFERENCES countries (id),
    city_id           BIGINT REFERENCES cities (id),
    rating_average    NUMERIC(3, 2) NOT NULL DEFAULT 0,
    rating_count      INTEGER      NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE user_roles (
    user_id UUID   NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id BIGINT NOT NULL REFERENCES roles (id),
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE businesses (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_user_id       UUID         NOT NULL UNIQUE REFERENCES users (id) ON DELETE CASCADE,
    business_name       VARCHAR(150) NOT NULL,
    description         VARCHAR(1000),
    logo_url            VARCHAR(500),
    registration_number VARCHAR(80),
    address             VARCHAR(300),
    contact_phone       VARCHAR(20),
    contact_email       VARCHAR(255),
    verification_status VARCHAR(20)  NOT NULL DEFAULT 'UNVERIFIED' CHECK (verification_status IN ('UNVERIFIED', 'PENDING', 'VERIFIED', 'REJECTED')),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE seller_verifications (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    business_id         UUID REFERENCES businesses (id) ON DELETE CASCADE,
    verification_type   VARCHAR(40) NOT NULL,
    document_reference  VARCHAR(300) NOT NULL,   -- private object key, never a public URL
    verification_status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (verification_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    review_note         VARCHAR(500),
    reviewed_by         UUID REFERENCES users (id),
    reviewed_at         TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_seller_verifications_status ON seller_verifications (verification_status);

CREATE TABLE verification_codes (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    channel    VARCHAR(10) NOT NULL CHECK (channel IN ('EMAIL', 'PHONE')),
    purpose    VARCHAR(20) NOT NULL CHECK (purpose IN ('VERIFY', 'PASSWORD_RESET')),
    code_hash  VARCHAR(100) NOT NULL,
    attempts   INTEGER     NOT NULL DEFAULT 0,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_verification_codes_user ON verification_codes (user_id, purpose, channel);

CREATE TABLE refresh_tokens (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash VARCHAR(100) NOT NULL UNIQUE,
    device_info VARCHAR(200),
    expires_at TIMESTAMPTZ  NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_refresh_tokens_user ON refresh_tokens (user_id);

CREATE TABLE device_tokens (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token      VARCHAR(400) NOT NULL UNIQUE,
    platform   VARCHAR(20)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_device_tokens_user ON device_tokens (user_id);

CREATE TABLE user_blocks (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    blocker_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    blocked_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (blocker_id, blocked_id),
    CHECK (blocker_id <> blocked_id)
);

-- ---------------------------------------------------------------------
-- Categories
-- ---------------------------------------------------------------------
CREATE TABLE categories (
    id                 BIGSERIAL PRIMARY KEY,
    parent_category_id BIGINT REFERENCES categories (id),
    category_name      VARCHAR(100) NOT NULL,
    description        VARCHAR(300),
    icon               VARCHAR(50),
    display_order      INTEGER      NOT NULL DEFAULT 0,
    is_active          BOOLEAN      NOT NULL DEFAULT TRUE
);
CREATE INDEX ix_categories_parent ON categories (parent_category_id);

-- Country-specific availability. No rows for a category = available in every country.
CREATE TABLE category_countries (
    category_id BIGINT NOT NULL REFERENCES categories (id) ON DELETE CASCADE,
    country_id  BIGINT NOT NULL REFERENCES countries (id) ON DELETE CASCADE,
    PRIMARY KEY (category_id, country_id)
);

-- ---------------------------------------------------------------------
-- Listings
-- ---------------------------------------------------------------------
CREATE TABLE listings (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    seller_id         UUID          NOT NULL REFERENCES users (id),
    category_id       BIGINT        NOT NULL REFERENCES categories (id),
    title             VARCHAR(200)  NOT NULL,
    description       TEXT          NOT NULL,
    price             NUMERIC(14, 2) NOT NULL CHECK (price >= 0),
    currency_id       BIGINT        NOT NULL REFERENCES currencies (id),
    product_condition VARCHAR(30)   NOT NULL CHECK (product_condition IN ('BRAND_NEW', 'LIKE_NEW', 'EXCELLENT', 'GOOD', 'FAIR', 'FOR_PARTS_OR_REPAIR')),
    negotiable        BOOLEAN       NOT NULL DEFAULT FALSE,
    country_id        BIGINT        NOT NULL REFERENCES countries (id),
    city_id           BIGINT        NOT NULL REFERENCES cities (id),
    location_id       BIGINT REFERENCES locations (id),
    latitude          DOUBLE PRECISION CHECK (latitude BETWEEN -90 AND 90),
    longitude         DOUBLE PRECISION CHECK (longitude BETWEEN -180 AND 180),
    listing_status    VARCHAR(30)   NOT NULL CHECK (listing_status IN ('DRAFT', 'PENDING_MODERATION', 'ACTIVE', 'SOLD', 'EXPIRED', 'REJECTED', 'SUSPENDED', 'DELETED')),
    moderation_note   VARCHAR(500),
    view_count        BIGINT        NOT NULL DEFAULT 0,
    featured_until    TIMESTAMPTZ,
    sold_to_user_id   UUID REFERENCES users (id),
    sold_at           TIMESTAMPTZ,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    expires_at        TIMESTAMPTZ   NOT NULL
);
CREATE INDEX ix_listings_status_created ON listings (listing_status, created_at DESC);
CREATE INDEX ix_listings_status_expires ON listings (listing_status, expires_at);
CREATE INDEX ix_listings_seller ON listings (seller_id, listing_status);
CREATE INDEX ix_listings_category ON listings (category_id, listing_status);
CREATE INDEX ix_listings_geo ON listings (country_id, city_id);
CREATE INDEX ix_listings_coords ON listings (latitude, longitude);
CREATE INDEX ix_listings_price ON listings (price);
CREATE INDEX ix_listings_title_trgm ON listings USING gin (lower(title) gin_trgm_ops);
CREATE INDEX ix_listings_desc_trgm ON listings USING gin (lower(description) gin_trgm_ops);

CREATE TABLE listing_images (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id    UUID         NOT NULL REFERENCES listings (id) ON DELETE CASCADE,
    image_url     VARCHAR(500) NOT NULL,
    display_order INTEGER      NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_listing_images_listing ON listing_images (listing_id, display_order);

CREATE TABLE favorites (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    listing_id UUID        NOT NULL REFERENCES listings (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, listing_id)
);
CREATE INDEX ix_favorites_listing ON favorites (listing_id);

CREATE TABLE listing_views (
    id         BIGSERIAL PRIMARY KEY,
    listing_id UUID        NOT NULL REFERENCES listings (id) ON DELETE CASCADE,
    viewer_id  UUID REFERENCES users (id) ON DELETE SET NULL,
    viewed_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_listing_views_listing ON listing_views (listing_id, viewed_at);

CREATE TABLE search_queries (
    id           BIGSERIAL PRIMARY KEY,
    user_id      UUID REFERENCES users (id) ON DELETE SET NULL,
    query_text   VARCHAR(200) NOT NULL,
    result_count INTEGER      NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------------
-- Messaging
-- ---------------------------------------------------------------------
CREATE TABLE conversations (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id             UUID REFERENCES listings (id) ON DELETE SET NULL,
    buyer_id               UUID        NOT NULL REFERENCES users (id),
    seller_id              UUID        NOT NULL REFERENCES users (id),
    last_message_preview   VARCHAR(200),
    last_message_sender_id UUID,
    last_message_at        TIMESTAMPTZ,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (buyer_id <> seller_id)
);
CREATE UNIQUE INDEX ux_conversations_pair ON conversations (COALESCE(listing_id, '00000000-0000-0000-0000-000000000000'::uuid), buyer_id, seller_id);
CREATE INDEX ix_conversations_buyer ON conversations (buyer_id, updated_at DESC);
CREATE INDEX ix_conversations_seller ON conversations (seller_id, updated_at DESC);

CREATE TABLE conversation_participants (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id UUID        NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    user_id         UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    joined_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_read_at    TIMESTAMPTZ,
    UNIQUE (conversation_id, user_id)
);
CREATE INDEX ix_conv_participants_user ON conversation_participants (user_id);

CREATE TABLE messages (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id UUID        NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    sender_id       UUID        NOT NULL REFERENCES users (id),
    message_type    VARCHAR(10) NOT NULL CHECK (message_type IN ('TEXT', 'IMAGE', 'OFFER')),
    message_content VARCHAR(2000),
    attachment_url  VARCHAR(500),
    offer_amount    NUMERIC(14, 2),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at         TIMESTAMPTZ
);
CREATE INDEX ix_messages_conversation ON messages (conversation_id, created_at DESC);
CREATE INDEX ix_messages_unread ON messages (conversation_id, sender_id) WHERE read_at IS NULL;

-- ---------------------------------------------------------------------
-- Reviews
-- ---------------------------------------------------------------------
CREATE TABLE reviews (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reviewer_id          UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    reviewee_id          UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    listing_id           UUID REFERENCES listings (id) ON DELETE SET NULL,
    overall_rating       INTEGER     NOT NULL CHECK (overall_rating BETWEEN 1 AND 5),
    communication_rating INTEGER CHECK (communication_rating BETWEEN 1 AND 5),
    accuracy_rating      INTEGER CHECK (accuracy_rating BETWEEN 1 AND 5),
    reliability_rating   INTEGER CHECK (reliability_rating BETWEEN 1 AND 5),
    comment              VARCHAR(1000),
    status               VARCHAR(10) NOT NULL DEFAULT 'VISIBLE' CHECK (status IN ('VISIBLE', 'HIDDEN')),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (reviewer_id <> reviewee_id)
);
CREATE UNIQUE INDEX ux_reviews_once ON reviews (reviewer_id, reviewee_id, COALESCE(listing_id, '00000000-0000-0000-0000-000000000000'::uuid));
CREATE INDEX ix_reviews_reviewee ON reviews (reviewee_id, status, created_at DESC);

-- ---------------------------------------------------------------------
-- Orders & payments
-- ---------------------------------------------------------------------
CREATE TABLE orders (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    buyer_id        UUID          NOT NULL REFERENCES users (id),
    seller_id       UUID          NOT NULL REFERENCES users (id),
    listing_id      UUID          NOT NULL REFERENCES listings (id),
    agreed_price    NUMERIC(14, 2) NOT NULL CHECK (agreed_price >= 0),
    currency_id     BIGINT        NOT NULL REFERENCES currencies (id),
    order_status    VARCHAR(20)   NOT NULL CHECK (order_status IN ('PENDING', 'CONFIRMED', 'COMPLETED', 'CANCELLED', 'DISPUTED')),
    delivery_method VARCHAR(30)   NOT NULL CHECK (delivery_method IN ('COLLECTION', 'SELLER_DELIVERY', 'PLATFORM_DELIVERY')),
    notes           VARCHAR(500),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    completed_at    TIMESTAMPTZ,
    CHECK (buyer_id <> seller_id)
);
CREATE INDEX ix_orders_buyer ON orders (buyer_id, created_at DESC);
CREATE INDEX ix_orders_seller ON orders (seller_id, created_at DESC);
CREATE INDEX ix_orders_listing ON orders (listing_id);

CREATE TABLE payment_providers (
    id                      BIGSERIAL PRIMARY KEY,
    provider_code           VARCHAR(30)  NOT NULL,
    provider_name           VARCHAR(100) NOT NULL,
    country_id              BIGINT REFERENCES countries (id),   -- NULL = every country
    is_active               BOOLEAN      NOT NULL DEFAULT FALSE,
    configuration_reference VARCHAR(100)                        -- name of the secret/config entry, never the secret itself
);
CREATE UNIQUE INDEX ux_payment_providers ON payment_providers (provider_code, COALESCE(country_id, 0));

CREATE TABLE payments (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    internal_reference VARCHAR(60)    NOT NULL UNIQUE,
    purpose            VARCHAR(20)    NOT NULL CHECK (purpose IN ('ORDER', 'SUBSCRIPTION', 'PROMOTION')),
    subject_id         UUID           NOT NULL,
    order_id           UUID REFERENCES orders (id),
    payer_id           UUID           NOT NULL REFERENCES users (id),
    provider_id        BIGINT         NOT NULL REFERENCES payment_providers (id),
    provider_reference VARCHAR(120),
    idempotency_key    VARCHAR(100),
    amount             NUMERIC(14, 2) NOT NULL CHECK (amount >= 0),
    refunded_amount    NUMERIC(14, 2) NOT NULL DEFAULT 0,
    commission_amount  NUMERIC(14, 2) NOT NULL DEFAULT 0,
    currency_id        BIGINT         NOT NULL REFERENCES currencies (id),
    country_id         BIGINT REFERENCES countries (id),
    payment_status     VARCHAR(30)    NOT NULL CHECK (payment_status IN ('PENDING', 'PROCESSING', 'SUCCESSFUL', 'FAILED', 'CANCELLED', 'REFUNDED', 'PARTIALLY_REFUNDED')),
    payment_method     VARCHAR(30),
    authorization_url  VARCHAR(1000),
    failure_reason     VARCHAR(300),
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    paid_at            TIMESTAMPTZ
);
CREATE UNIQUE INDEX ux_payments_idem ON payments (payer_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE UNIQUE INDEX ux_payments_provider_ref ON payments (provider_id, provider_reference) WHERE provider_reference IS NOT NULL;
CREATE INDEX ix_payments_order ON payments (order_id);
CREATE INDEX ix_payments_payer ON payments (payer_id, created_at DESC);
CREATE INDEX ix_payments_status ON payments (payment_status, paid_at);

CREATE TABLE payment_events (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_id      UUID REFERENCES payments (id),
    provider_code   VARCHAR(30)  NOT NULL,
    event_reference VARCHAR(150) NOT NULL,
    event_type      VARCHAR(60)  NOT NULL,
    event_status    VARCHAR(30)  NOT NULL,
    payload         TEXT,
    received_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (provider_code, event_reference)          -- duplicate webhook prevention
);

-- ---------------------------------------------------------------------
-- Delivery
-- ---------------------------------------------------------------------
CREATE TABLE delivery_partners (
    id                 BIGSERIAL PRIMARY KEY,
    partner_code       VARCHAR(40)   NOT NULL UNIQUE,
    partner_name       VARCHAR(120)  NOT NULL,
    country_id         BIGINT REFERENCES countries (id),
    integration_type   VARCHAR(10)   NOT NULL CHECK (integration_type IN ('MANUAL', 'API')),
    base_fee           NUMERIC(10, 2) NOT NULL DEFAULT 0,
    per_km_fee         NUMERIC(10, 2) NOT NULL DEFAULT 0,
    currency_id        BIGINT        NOT NULL REFERENCES currencies (id),
    is_active          BOOLEAN       NOT NULL DEFAULT FALSE
);

CREATE TABLE delivery_orders (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id            UUID           NOT NULL REFERENCES orders (id),
    partner_id          BIGINT         NOT NULL REFERENCES delivery_partners (id),
    collection_address  VARCHAR(300)   NOT NULL,
    destination_address VARCHAR(300)   NOT NULL,
    destination_lat     DOUBLE PRECISION,
    destination_lng     DOUBLE PRECISION,
    delivery_fee        NUMERIC(10, 2) NOT NULL DEFAULT 0,
    currency_id         BIGINT         NOT NULL REFERENCES currencies (id),
    delivery_status     VARCHAR(30)    NOT NULL CHECK (delivery_status IN ('REQUESTED', 'QUOTED', 'CONFIRMED', 'AWAITING_COLLECTION', 'COLLECTED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY', 'DELIVERED', 'FAILED', 'CANCELLED', 'DISPUTED')),
    tracking_reference  VARCHAR(80),
    cancel_reason       VARCHAR(300),
    created_at          TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX ix_delivery_orders_order ON delivery_orders (order_id);

CREATE TABLE delivery_tracking (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    delivery_order_id    UUID        NOT NULL REFERENCES delivery_orders (id) ON DELETE CASCADE,
    status               VARCHAR(30) NOT NULL,
    location_description VARCHAR(300),
    source               VARCHAR(20) NOT NULL DEFAULT 'SYSTEM',
    event_reference      VARCHAR(120),
    event_timestamp      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_delivery_tracking_order ON delivery_tracking (delivery_order_id, event_timestamp);
CREATE UNIQUE INDEX ux_delivery_tracking_event ON delivery_tracking (delivery_order_id, event_reference) WHERE event_reference IS NOT NULL;

-- ---------------------------------------------------------------------
-- Monetisation
-- ---------------------------------------------------------------------
CREATE TABLE subscription_plans (
    id              BIGSERIAL PRIMARY KEY,
    plan_name       VARCHAR(80)    NOT NULL,
    tier            VARCHAR(10)    NOT NULL CHECK (tier IN ('FREE', 'STANDARD', 'PREMIUM')),
    description     VARCHAR(500),
    price           NUMERIC(14, 2) NOT NULL CHECK (price >= 0),
    currency_id     BIGINT         NOT NULL REFERENCES currencies (id),
    country_id      BIGINT REFERENCES countries (id),
    duration_days   INTEGER        NOT NULL CHECK (duration_days > 0),
    listing_limit   INTEGER        NOT NULL CHECK (listing_limit > 0),
    analytics_level VARCHAR(10)    NOT NULL DEFAULT 'NONE' CHECK (analytics_level IN ('NONE', 'BASIC', 'ADVANCED')),
    is_active       BOOLEAN        NOT NULL DEFAULT TRUE
);

CREATE TABLE subscriptions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    seller_id           UUID        NOT NULL REFERENCES users (id),
    plan_id             BIGINT      NOT NULL REFERENCES subscription_plans (id),
    subscription_status VARCHAR(20) NOT NULL CHECK (subscription_status IN ('PENDING_PAYMENT', 'ACTIVE', 'EXPIRED', 'CANCELLED')),
    started_at          TIMESTAMPTZ,
    expires_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_subscriptions_seller ON subscriptions (seller_id, subscription_status);

CREATE TABLE promotion_packages (
    id             BIGSERIAL PRIMARY KEY,
    package_name   VARCHAR(80)    NOT NULL,
    promotion_type VARCHAR(20)    NOT NULL CHECK (promotion_type IN ('FEATURED')),
    description    VARCHAR(300),
    price          NUMERIC(14, 2) NOT NULL CHECK (price >= 0),
    currency_id    BIGINT         NOT NULL REFERENCES currencies (id),
    country_id     BIGINT REFERENCES countries (id),
    duration_days  INTEGER        NOT NULL CHECK (duration_days > 0),
    is_active      BOOLEAN        NOT NULL DEFAULT TRUE
);

CREATE TABLE promotions (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id       UUID        NOT NULL REFERENCES listings (id),
    owner_id         UUID        NOT NULL REFERENCES users (id),
    package_id       BIGINT      NOT NULL REFERENCES promotion_packages (id),
    promotion_type   VARCHAR(20) NOT NULL,
    start_date       TIMESTAMPTZ,
    end_date         TIMESTAMPTZ,
    promotion_status VARCHAR(20) NOT NULL CHECK (promotion_status IN ('PENDING_PAYMENT', 'ACTIVE', 'EXPIRED', 'CANCELLED')),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_promotions_listing ON promotions (listing_id, promotion_status);

CREATE TABLE advertisements (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    advertiser_id   UUID         NOT NULL REFERENCES users (id),
    campaign_name   VARCHAR(150) NOT NULL,
    image_url       VARCHAR(500) NOT NULL,
    target_url      VARCHAR(500) NOT NULL,
    placement       VARCHAR(30)  NOT NULL CHECK (placement IN ('HOME_BANNER', 'SEARCH_BANNER', 'LISTING_DETAIL')),
    country_id      BIGINT REFERENCES countries (id),
    start_date      TIMESTAMPTZ  NOT NULL,
    end_date        TIMESTAMPTZ  NOT NULL,
    campaign_status VARCHAR(20)  NOT NULL CHECK (campaign_status IN ('DRAFT', 'ACTIVE', 'PAUSED', 'ENDED')),
    amount_paid     NUMERIC(14, 2) NOT NULL DEFAULT 0,
    currency_id     BIGINT REFERENCES currencies (id),
    impressions     BIGINT       NOT NULL DEFAULT 0,
    clicks          BIGINT       NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_ads_active ON advertisements (campaign_status, placement, start_date, end_date);

-- ---------------------------------------------------------------------
-- Moderation, audit, notifications, settings
-- ---------------------------------------------------------------------
CREATE TABLE reports (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reporter_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    reported_user_id UUID REFERENCES users (id) ON DELETE SET NULL,
    listing_id       UUID REFERENCES listings (id) ON DELETE SET NULL,
    conversation_id  UUID REFERENCES conversations (id) ON DELETE SET NULL,
    report_type      VARCHAR(30) NOT NULL CHECK (report_type IN ('LISTING', 'USER', 'CONVERSATION', 'SELLER_COMPLAINT', 'DELIVERY', 'PAYMENT', 'REVIEW')),
    reason           VARCHAR(30) NOT NULL,
    description      VARCHAR(1000),
    report_status    VARCHAR(20) NOT NULL DEFAULT 'OPEN' CHECK (report_status IN ('OPEN', 'UNDER_REVIEW', 'RESOLVED', 'DISMISSED')),
    resolution_note  VARCHAR(1000),
    assigned_to      UUID REFERENCES users (id),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at      TIMESTAMPTZ
);
CREATE INDEX ix_reports_status ON reports (report_status, created_at DESC);
CREATE INDEX ix_reports_listing ON reports (listing_id);

CREATE TABLE moderation_actions (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    moderator_id UUID        NOT NULL REFERENCES users (id),
    target_type  VARCHAR(30) NOT NULL,
    target_id    VARCHAR(64) NOT NULL,
    action_type  VARCHAR(30) NOT NULL,
    reason       VARCHAR(500),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_moderation_actions_target ON moderation_actions (target_type, target_id);

CREATE TABLE audit_logs (
    id          BIGSERIAL PRIMARY KEY,
    actor_id    UUID,
    action      VARCHAR(80) NOT NULL,
    entity_type VARCHAR(50),
    entity_id   VARCHAR(64),
    metadata    TEXT,
    ip_address  VARCHAR(64),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_logs_actor ON audit_logs (actor_id, occurred_at DESC);
CREATE INDEX ix_audit_logs_entity ON audit_logs (entity_type, entity_id);

CREATE TABLE notifications (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    notification_type VARCHAR(40)  NOT NULL,
    title             VARCHAR(150) NOT NULL,
    message           VARCHAR(500) NOT NULL,
    reference_type    VARCHAR(30),
    reference_id      VARCHAR(64),
    is_read           BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_notifications_user ON notifications (user_id, is_read, created_at DESC);

CREATE TABLE marketplace_settings (
    setting_key   VARCHAR(100) PRIMARY KEY,
    setting_value VARCHAR(500) NOT NULL,
    updated_by    UUID,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
