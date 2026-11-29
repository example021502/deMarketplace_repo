# deMarket backend

Spring Boot 3.5 / Java 21 / PostgreSQL REST + WebSocket API for the deMarket marketplace (Zimbabwe first, built to extend
to other African markets). The product requirements are in `deMarketplace pj specifications.docx`.

```
com.demarket
├── common      config, security (JWT, HTTPS, rate limit), exceptions, audit log, file storage
├── auth        register / login / refresh / OTP / password reset
├── user        profiles, blocking, account deactivation          ├── business   business profile + seller verification
├── location    countries, regions, cities, areas, currencies     ├── category   category tree (admin managed)
├── listing     listings, images, favourites, quota, expiry job   ├── search     full text, filters, nearby (haversine), suggestions
├── messaging   conversations + STOMP/WebSocket at /ws            ├── review     ratings, eligibility, moderation
├── order       order lifecycle                                    ├── payment    gateways (manual, Paystack, Flutterwave), webhooks
├── delivery    quotes, bookings, tracking, courier webhooks       ├── subscription / promotion   paid plans & featured listings
├── advertising ads + campaigns                                    ├── analytics  seller statistics by plan level
├── moderation  reports and moderator actions                      ├── notification  in-app + FCM push
└── admin       back-office API (/api/v1/admin/**), settings
```

## Run it

Prerequisites: JDK 21, PostgreSQL 14+ (or Docker). The database is created and migrated for you by Flyway - you only need
an empty database and a user that owns it.

```sh
# 1. database (skip if you already have one)
createdb demarket   # or: docker compose up -d db

# 2. a development TLS certificate (the API only speaks HTTPS)
scripts/generate-dev-cert.sh            # Windows: powershell -File scripts/generate-dev-cert.ps1

# 3. configuration
cp .env.example .env                    # fill in DB_PASSWORD, JWT_SECRET, SSL_KEYSTORE_PASSWORD ...
export $(grep -v '^#' .env | xargs)     # PowerShell: set the same variables in $env:

# 4. run
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

* API: `https://localhost:8443/api/v1`  - Swagger UI: `https://localhost:8443/swagger-ui.html`
* The `dev` profile prints OTP codes to the log (no SMS/e-mail provider is wired in yet - see `ContactMessenger`).
* Set `ADMIN_EMAIL` / `ADMIN_PASSWORD` once to create the first administrator.
* Everything in Docker: `docker compose up --build` (reads `.env`; put your keystore in `./certs`).

### Tests

```sh
mvn verify
```

Integration tests start a real **embedded PostgreSQL**, run the Flyway migrations, let Hibernate validate the mapping,
and then drive the API end to end (sign-up -> listing -> search -> chat -> order -> payment -> delivery -> review ->
back-office). No Docker is needed.

## Security design

| Concern | How it is handled |
| --- | --- |
| **HTTPS only** | Spring serves TLS (`server.ssl.*`, TLS 1.2/1.3). `HttpsEnforcementFilter` answers any non-secure request with `403 HTTPS_REQUIRED` (it honours `X-Forwarded-Proto` from a trusted proxy), and HSTS is sent. `StartupSafetyCheck` refuses to start a `prod` profile with enforcement off. |
| **Current user** | Every controller method takes `@AuthenticationPrincipal AuthenticatedUser user`; `user.getUserId()` comes from the verified JWT - never from the request body or URL. On public endpoints `user` is `null`. Services re-check ownership (e.g. a non-participant gets *404*, not *403*, so existence is not leaked). |
| **Tokens** | 15-minute HS256 access tokens; 30-day refresh tokens stored only as hashes, rotated on every use, with reuse detection (replaying an already-used token is treated as theft and revokes all of that user's sessions). Suspending a user or changing roles revokes their refresh tokens. |
| **Passwords / OTP** | BCrypt(12), lock-out after repeated failures, identical errors for unknown user and wrong password, OTP codes stored as HMAC hashes with attempt limits and resend cool-down. |
| **Abuse** | Fixed-window rate limiter, stricter on `/auth`. Bean validation on all input. Pagination capped at 50. |
| **Uploads** | Images are content-sniffed and **re-encoded** (strips EXIF/GPS and any payload); URLs a user submits must be ones they uploaded. Verification documents are stored in a private location and only an administrator can download them - every download is audit-logged. |
| **Privacy** | Listing coordinates are rounded for everyone except the owner. Contact details are never exposed in public DTOs. |
| **Payments** | The platform never holds money. Manual payments are *recorded*: the payer says "I paid", the **receiving seller** confirms. Gateway webhooks are signature-verified and de-duplicated by `(provider, event)`; the paid amount and currency are verified against what the server charged (a mismatch fails the payment and is audit-logged). |
| **Delivery** | Status can only move along a state machine; courier webhooks are HMAC-SHA256 signed with a per-partner secret; for courier deliveries the buyer cannot self-certify receipt. |
| **Auditability** | `audit_logs` records security-relevant and administrative actions (with IP); `moderation_actions` records content decisions. |
| **Secrets** | Environment variables only - nothing secret is committed. |

Roles: `USER`, `MODERATOR` (reports + listing moderation), `ADMIN` (everything, incl. verification documents, catalogue,
revenue). A moderator cannot suspend staff; nobody can suspend themselves or remove their own admin role.

## API overview (all under `/api/v1`)

| Area | Endpoints |
| --- | --- |
| Auth | `POST /auth/register, /login, /refresh, /logout, /verify-phone, /verify-email, /resend-code, /forgot-password, /reset-password, /change-password` |
| Users | `GET/PUT/DELETE /users/me`, `POST /users/me/avatar`, `GET /users/me/blocks`, `POST/DELETE /users/me/blocks/{userId}`, `GET /users/me/listings`, `GET /users/{id}`, `GET /users/{id}/reviews` |
| Business | `POST /businesses`, `GET /businesses/me`, `GET/PUT /businesses/{id}`, `POST/GET /businesses/{id}/verification` (multipart upload) |
| Reference | `GET /locations/countries`, `/locations/countries/{id}/regions`, `/locations/regions/{id}/cities`, `/locations/cities/{id}/areas`, `/locations/currencies`, `GET /categories` |
| Listings | `GET/POST /listings`, `GET/PUT/DELETE /listings/{id}`, `PATCH /listings/{id}/status`, `GET /favorites`, `POST/DELETE /favorites/{listingId}` |
| Search | `GET /search`, `/search/nearby`, `/search/suggestions`, `/categories/{id}/listings` |
| Media | `POST /media/images` (multipart) |
| Messaging | `POST/GET /conversations`, `GET/POST /conversations/{id}/messages`, `POST /conversations/{id}/read, /report`, WebSocket `wss://host/ws` |
| Orders | `POST/GET /orders`, `GET /orders/{id}`, `PATCH /orders/{id}/status`, `POST /orders/{id}/dispute` |
| Payments | `GET /payments/providers`, `POST /payments/initialize` (+`Idempotency-Key`), `GET /payments/mine, /order/{id}, /{id}`, manual `paid`/`confirm`, `POST /payments/webhooks/{provider}` |
| Delivery | `GET /delivery/quotes`, `POST /delivery/bookings`, `GET /delivery/{id}, /{id}/tracking, /order/{orderId}`, `POST /delivery/{id}/cancel, /status, /confirm, /dispute`, `POST /delivery/webhooks/{partner}` |
| Money features | `GET /subscriptions/plans, /subscriptions/me`, `POST /subscriptions`, `POST /subscriptions/{id}/cancel`, `GET /promotions/packages, /promotions/me, /promotions/{id}/analytics`, `POST /promotions`, `GET /analytics/seller`, `GET /ads`, `POST /ads/{id}/click` |
| Other | `/reviews`, `/reports`, `/notifications`, `/notifications/devices` |
| Back-office | `/admin/dashboard, /revenue, /users, /listings, /reports, /verifications, /categories, /subscription-plans, /promotion-packages, /settings, /reviews, /ads, /audit-logs` |

Errors are always `{ "timestamp", "status", "code", "message", "path" }` (plus `fieldErrors` for validation).
Lists are `{ items, page, size, totalItems, totalPages, hasNext }`.

## Decisions & limitations you should know about

* **SMS / e-mail delivery is not connected.** `ContactMessenger` logs codes only in the dev profile; plug a provider
  (e.g. Twilio, Africa's Talking, SES) into `SmsGateway` and the mail sender before going live.
* **Single instance assumptions:** the rate limiter, cache and scheduled jobs (`ListingScheduler`, subscription / promotion
  expiry, payment reconciliation) are in-process. Before scaling out use Redis for the first two and a scheduler lock
  (e.g. ShedLock) for the third.
* **Payments** - Paystack and Flutterwave adapters are implemented but disabled (`payment_providers.is_active = false`) and
  untested against the live gateways; only the manual/direct provider is active. Enable per country in the database after
  configuring keys and verifying with each provider's sandbox. EcoCash / OneMoney / Zimswitch go through those gateways or a
  new `PaymentGateway` implementation.
* **Delivery partners** - only `seller` (seller arranged) is active. Real couriers implement `CourierGateway` and push
  status updates to `/delivery/webhooks/{partner}`.
* **Data protection** - verification documents and phone numbers are personal data. Define a retention period and a
  deletion procedure to meet the Zimbabwe Cyber and Data Protection Act before launch (deactivation currently soft-deletes).
* **Restoring a suspended account** does not automatically reinstate that user's listings; moderators re-approve them.
