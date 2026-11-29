# deMarket app (Flutter)

User interface for the deMarket marketplace: browse and search, post listings, chat, orders, payments, delivery tracking,
reviews, business verification, subscriptions and seller analytics.

## Run

```sh
flutter pub get
flutter run --dart-define=API_BASE_URL=https://<host>:8443/api/v1
```

`API_BASE_URL` must be `https://`; the app throws at start-up otherwise. Without it the defaults are
`https://10.0.2.2:8443/api/v1` (Android emulator) and `https://localhost:8443/api/v1`. Debug builds trust the backend's
self-signed development certificate for the API host only (`--dart-define=ALLOW_DEV_CERT=false` disables that).

## Structure

```
lib/
  app/        router (go_router, sign-in gating) and bottom-navigation shell
  core/       api client (Dio, token refresh), typed Api, providers (Riverpod), theme, shared widgets
  models/     DTO models, parsed defensively
  features/   auth, browse, listing, chat, orders (orders/payments/delivery/reviews), account, common pickers
```

Tokens are kept in the platform secure store. Browsing is open to guests; anything that acts on an account sends the guest
to the login screen and returns afterwards.

## Check

```sh
flutter analyze
flutter test
```
