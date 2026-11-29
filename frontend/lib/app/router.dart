import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../core/api/api.dart';
import '../core/providers.dart';
import '../features/account/account_screens.dart';
import '../features/auth/auth_screens.dart';
import '../features/browse/browse_screens.dart';
import '../features/chat/chat_screens.dart';
import '../features/listing/listing_detail_screen.dart';
import '../features/listing/listing_form_screen.dart';
import '../features/listing/listing_lists.dart';
import '../features/orders/order_screens.dart';
import 'shell.dart';

/// Pages a guest may open. Everything else requires a signed-in user and sends guests to the login screen.
bool _isPublic(String path) {
  const exact = {'/splash', '/welcome', '/login', '/register', '/verify', '/forgot-password', '/home', '/categories', '/messages', '/account', '/search', '/nearby'};
  if (exact.contains(path)) return true;
  if (path.startsWith('/category/') || path.startsWith('/seller/')) return true;
  if (path.startsWith('/listing/')) {
    final rest = path.substring('/listing/'.length);
    return !rest.contains('/') && rest != 'new';
  }
  return false;
}

final routerProvider = Provider<GoRouter>((ref) {
  final refresh = ValueNotifier<int>(0);
  ref.listen(sessionProvider, (_, _) => refresh.value++);
  ref.onDispose(refresh.dispose);

  return GoRouter(
    initialLocation: '/splash',
    refreshListenable: refresh,
    redirect: (context, state) {
      final session = ref.read(sessionProvider);
      final path = state.uri.path;
      if (session.isLoading) return path == '/splash' ? null : '/splash';
      final signedIn = session.value != null;
      if (path == '/splash') return signedIn ? '/home' : '/welcome';
      if (!signedIn && !_isPublic(path)) return '/login?from=${Uri.encodeComponent(state.uri.toString())}';
      if (signedIn && (path == '/welcome' || path == '/login' || path == '/register')) return '/home';
      return null;
    },
    routes: [
      GoRoute(path: '/splash', builder: (c, s) => const SplashScreen()),
      GoRoute(path: '/welcome', builder: (c, s) => const WelcomeScreen()),
      GoRoute(path: '/login', builder: (c, s) => LoginScreen(redirect: s.uri.queryParameters['from'])),
      GoRoute(path: '/register', builder: (c, s) => const RegisterScreen()),
      GoRoute(
        path: '/verify',
        builder: (c, s) {
          final extra = (s.extra as Map?) ?? const {};
          return VerifyScreen(identifier: '${extra['identifier'] ?? ''}', channel: '${extra['channel'] ?? 'phone'}');
        },
      ),
      GoRoute(path: '/forgot-password', builder: (c, s) => const ForgotPasswordScreen()),
      StatefulShellRoute.indexedStack(
        builder: (c, s, shell) => AppShell(shell: shell),
        branches: [
          StatefulShellBranch(routes: [GoRoute(path: '/home', builder: (c, s) => const HomeScreen())]),
          StatefulShellBranch(routes: [GoRoute(path: '/categories', builder: (c, s) => const CategoriesScreen())]),
          StatefulShellBranch(routes: [GoRoute(path: '/messages', builder: (c, s) => const ConversationsScreen())]),
          StatefulShellBranch(routes: [GoRoute(path: '/account', builder: (c, s) => const ProfileScreen())]),
        ],
      ),
      GoRoute(path: '/search', builder: (c, s) => SearchScreen(initial: s.extra is ListingQuery ? s.extra as ListingQuery : const ListingQuery())),
      GoRoute(path: '/nearby', builder: (c, s) => const SearchScreen(nearMe: true)),
      GoRoute(path: '/category/:id', builder: (c, s) => CategoryScreen(categoryId: int.tryParse(s.pathParameters['id']!) ?? 0, name: s.extra as String?)),
      GoRoute(path: '/listing/new', builder: (c, s) => const ListingFormScreen()),
      GoRoute(path: '/listing/:id', builder: (c, s) => ListingDetailScreen(id: s.pathParameters['id']!)),
      GoRoute(path: '/listing/:id/edit', builder: (c, s) => ListingFormScreen(editId: s.pathParameters['id'])),
      GoRoute(path: '/listing/:id/promote', builder: (c, s) => PromoteScreen(listingId: s.pathParameters['id']!)),
      GoRoute(path: '/seller/:id', builder: (c, s) => SellerProfileScreen(userId: s.pathParameters['id']!)),
      GoRoute(path: '/chat/:id', builder: (c, s) => ChatScreen(conversationId: s.pathParameters['id']!)),
      GoRoute(
        path: '/report',
        builder: (c, s) => ReportScreen(
          type: s.uri.queryParameters['type'] ?? 'LISTING',
          listingId: s.uri.queryParameters['listingId'],
          userId: s.uri.queryParameters['userId'],
          conversationId: s.uri.queryParameters['conversationId'],
        ),
      ),
      GoRoute(path: '/orders', builder: (c, s) => const OrdersScreen()),
      GoRoute(path: '/orders/:id', builder: (c, s) => OrderDetailScreen(orderId: s.pathParameters['id']!)),
      GoRoute(path: '/pay', builder: (c, s) => PayScreen(purpose: s.uri.queryParameters['purpose'] ?? 'ORDER', subjectId: s.uri.queryParameters['subjectId'] ?? '', title: s.uri.queryParameters['title'])),
      GoRoute(path: '/payments', builder: (c, s) => const PaymentsScreen()),
      GoRoute(path: '/payments/:id', builder: (c, s) => PaymentScreen(paymentId: s.pathParameters['id']!)),
      GoRoute(path: '/delivery/book/:orderId', builder: (c, s) => DeliveryBookScreen(orderId: s.pathParameters['orderId']!)),
      GoRoute(path: '/delivery/:id', builder: (c, s) => DeliveryScreen(deliveryId: s.pathParameters['id']!)),
      GoRoute(path: '/review', builder: (c, s) => ReviewScreen(userId: s.uri.queryParameters['userId'] ?? '', listingId: s.uri.queryParameters['listingId'])),
      GoRoute(path: '/notifications', builder: (c, s) => const NotificationsScreen()),
      GoRoute(path: '/favorites', builder: (c, s) => const FavoritesScreen()),
      GoRoute(path: '/my-listings', builder: (c, s) => const MyListingsScreen()),
      GoRoute(path: '/edit-profile', builder: (c, s) => const EditProfileScreen()),
      GoRoute(path: '/business', builder: (c, s) => const BusinessScreen()),
      GoRoute(path: '/plans', builder: (c, s) => const PlansScreen()),
      GoRoute(path: '/analytics', builder: (c, s) => const AnalyticsScreen()),
      GoRoute(path: '/settings', builder: (c, s) => const SettingsScreen()),
      GoRoute(path: '/change-password', builder: (c, s) => const ChangePasswordScreen()),
      GoRoute(path: '/blocked', builder: (c, s) => const BlockedUsersScreen()),
    ],
  );
});
