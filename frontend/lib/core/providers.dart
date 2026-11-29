import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../models/models.dart';
import 'api/api.dart';
import 'auth/token_store.dart';
import 'network/api_client.dart';

final tokenStoreProvider = Provider<TokenStore>((ref) => TokenStore());

final apiClientProvider = Provider<ApiClient>((ref) {
  return ApiClient(
    tokens: ref.watch(tokenStoreProvider),
    // The refresh token is no longer valid: drop the session so the router sends the user to sign in.
    onSessionExpired: () async => ref.read(sessionProvider.notifier).expire(),
  );
});

final apiProvider = Provider<Api>((ref) => Api(ref.watch(apiClientProvider).dio));

/// The signed-in user, or `null` for a guest. Starts in the loading state while a stored session is restored.
final sessionProvider = AsyncNotifierProvider<SessionNotifier, AppUser?>(SessionNotifier.new);

class SessionNotifier extends AsyncNotifier<AppUser?> {
  @override
  Future<AppUser?> build() async {
    final tokens = await ref.read(tokenStoreProvider).read();
    if (tokens == null) return null;
    try {
      return await ref.read(apiProvider).me();
    } catch (_) {
      // Offline at startup must not log the user out: keep the tokens and show a signed-out UI until retry.
      return null;
    }
  }

  Future<AppUser> login(String identifier, String password) async {
    final result = await ref.read(apiProvider).login(identifier, password);
    await ref.read(tokenStoreProvider).save(result.accessToken, result.refreshToken);
    state = AsyncData(result.user);
    return result.user;
  }

  /// Called after the user changes their own profile.
  void setUser(AppUser user) => state = AsyncData(user);

  Future<void> reload() async {
    try {
      state = AsyncData(await ref.read(apiProvider).me());
    } catch (_) {}
  }

  Future<void> logout() async {
    final store = ref.read(tokenStoreProvider);
    final tokens = await store.read();
    try {
      await ref.read(apiProvider).logout(tokens?.refresh);
    } catch (_) {}
    await store.clear();
    state = const AsyncData(null);
  }

  Future<void> expire() async {
    await ref.read(tokenStoreProvider).clear();
    state = const AsyncData(null);
  }
}

// ---------------------------------------------------------------- shared reference data (cached for the app's lifetime)

final categoriesProvider = FutureProvider<List<Category>>((ref) => ref.watch(apiProvider).categories());

final currenciesProvider = FutureProvider<List<Currency>>((ref) => ref.watch(apiProvider).currencies());

final countriesProvider = FutureProvider<List<Country>>((ref) => ref.watch(apiProvider).countries());

final regionsProvider = FutureProvider.family<List<Place>, int>((ref, countryId) => ref.watch(apiProvider).regions(countryId));

final citiesProvider = FutureProvider.family<List<Place>, int>((ref, regionId) => ref.watch(apiProvider).cities(regionId));

final areasProvider = FutureProvider.family<List<Place>, int>((ref, cityId) => ref.watch(apiProvider).areas(cityId));

// ---------------------------------------------------------------- badges

final unreadNotificationsProvider = FutureProvider.autoDispose<int>((ref) async {
  if (ref.watch(sessionProvider).value == null) return 0;
  return ref.watch(apiProvider).unreadNotifications();
});

final unreadMessagesProvider = FutureProvider.autoDispose<int>((ref) async {
  if (ref.watch(sessionProvider).value == null) return 0;
  return ref.watch(apiProvider).unreadMessages();
});
