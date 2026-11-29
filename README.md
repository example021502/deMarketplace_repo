# deMarket

A Zimbabwe-first marketplace for new and second-hand goods, designed to extend to the rest of Africa. Product scope comes
from `deMarketplace pj specifications.docx`.

| Folder | What it is |
|---|---|
| [`backend/`](backend/README.md) | Spring Boot 3.5 / Java 21 / PostgreSQL REST + WebSocket API (JWT auth, listings, search, chat, orders, payments, delivery, moderation, admin) |
| [`frontend/`](frontend/README.md) | Flutter app (Android, iOS, web) for buyers, sellers and businesses |

## Quick start

1. **Database** - create an empty PostgreSQL database (for example `createdb demarket`) and a user that owns it. Flyway creates
   the schema and seed data on first start. Nothing in this repository touches an existing PostgreSQL instance by itself.
2. **Backend** - follow "Run it" in [`backend/README.md`](backend/README.md): generate the dev TLS certificate, copy
   `.env.example` to `.env`, set `DB_PASSWORD`, `JWT_SECRET`, `SSL_KEYSTORE_PASSWORD`, then
   `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`. The API listens on `https://localhost:8443/api/v1`
   (Swagger UI at `/swagger-ui.html`; set `SWAGGER_ENABLED=false` in production). In the dev profile one-time codes are written to the console.
3. **App** - `cd frontend && flutter pub get && flutter run`. The default API URL is `https://10.0.2.2:8443/api/v1` on the
   Android emulator and `https://localhost:8443/api/v1` elsewhere; override it with
   `--dart-define=API_BASE_URL=https://your-host/api/v1`.

## HTTPS and identity

* The API only serves HTTPS (TLS keystore, HSTS, and an `HttpsEnforcementFilter` that rejects plain-HTTP requests that reach
  it through a proxy without `X-Forwarded-Proto: https`).
* The app refuses to start with a non-`https://` API URL, Android cleartext traffic is disabled, and the debug-only
  self-signed-certificate trust is limited to the configured API host and absent from release builds.
* Every controller takes `@AuthenticationPrincipal AuthenticatedUser user`; `user.getUserId()` is the id from the verified JWT
  and is the only source of "who is calling". It is `null` on public endpoints.

## Verification status

* Backend: 36 automated tests pass against a real (embedded) PostgreSQL, including Flyway migrations, Hibernate schema
  validation, an end-to-end buyer/seller/admin journey and the HTTPS rules.
* Frontend: `flutter analyze` is clean, unit/widget tests pass and `flutter build web` compiles. The app has **not** been run
  against the live backend, on a device, or on iOS; expect to find UI and integration issues the first time you do.

## Known limitations

* **SMS and e-mail are not connected.** Codes are logged in the dev profile only. Provide SMTP settings (`MAIL_*`) and an
  `SmsGateway` implementation for a Zimbabwean provider before going live.
* **Payment gateways** (Paystack, Flutterwave) are implemented from their documentation but untested against live accounts.
  The platform does not hold funds or act as escrow, as the specification requires; manual/mobile-money payments are
  confirmed by the seller.
* **Chat** in the app polls the REST API; the backend also exposes STOMP at `/ws` for a push-based client.
* **Push notifications**: the backend supports FCM when credentials are supplied; the app does not yet register device tokens.
* **No admin UI.** Administration is the `/api/v1/admin` API (documented in Swagger); a web console is not built.
* **Localisation**: the app is English-only with strings inline; Shona and Ndebele need an l10n pass.
* **Data protection**: verification documents are restricted to admins and every access is audit-logged, but retention
  periods and the Zimbabwe data-protection compliance review are policy decisions still to be made.
* Delivery partners are a pluggable adapter; only a manual / seller-arranged flow and the webhook contract are exercised.
