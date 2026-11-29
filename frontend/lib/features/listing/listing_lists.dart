import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/api/api.dart';
import '../../core/format.dart';
import '../../core/providers.dart';
import '../../core/widgets.dart';
import '../../models/models.dart';

// ------------------------------------------------------------------ favorites

class FavoritesScreen extends ConsumerWidget {
  const FavoritesScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final api = ref.watch(apiProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Saved items')),
      body: PagedView<ListingSummary>(
        layout: PagedLayout.grid,
        fetch: api.favorites,
        itemBuilder: (c, l) => ListingCard(listing: l.copyWith(favorite: true)),
        empty: EmptyView(
          icon: Icons.favorite_border,
          title: 'No saved items yet',
          message: 'Tap the heart on a listing to keep it here.',
          action: FilledButton(style: FilledButton.styleFrom(minimumSize: const Size(160, 44)), onPressed: () => context.go('/home'), child: const Text('Browse')),
        ),
      ),
    );
  }
}

// ------------------------------------------------------------------ my listings

class MyListingsScreen extends ConsumerStatefulWidget {
  const MyListingsScreen({super.key});

  @override
  ConsumerState<MyListingsScreen> createState() => _MyListingsScreenState();
}

class _MyListingsScreenState extends ConsumerState<MyListingsScreen> {
  String? _status;
  final _key = GlobalKey<PagedViewState<ListingSummary>>();

  static const _filters = [
    (null, 'All'),
    ('ACTIVE', 'Active'),
    ('PENDING_MODERATION', 'In review'),
    ('DRAFT', 'Drafts'),
    ('SOLD', 'Sold'),
    ('EXPIRED', 'Expired'),
    ('REJECTED', 'Rejected'),
  ];

  Future<void> _action(ListingSummary l, String action) async {
    final api = ref.read(apiProvider);
    try {
      switch (action) {
        case 'edit':
          await context.push('/listing/${l.id}/edit');
        case 'promote':
          await context.push('/listing/${l.id}/promote');
        case 'sold':
          if (!await confirm(context, title: 'Mark as sold?', message: 'Buyers who saved this item will be told it is gone.', action: 'Mark as sold')) return;
          await api.setListingStatus(l.id, 'SOLD');
        case 'relist':
          await api.setListingStatus(l.id, 'ACTIVE');
        case 'draft':
          await api.setListingStatus(l.id, 'DRAFT');
        case 'delete':
          if (!await confirm(context, title: 'Delete this listing?', message: 'It will be removed from the marketplace.', action: 'Delete', destructive: true)) return;
          await api.deleteListing(l.id);
      }
      _key.currentState?.refresh();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final api = ref.watch(apiProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('My listings')),
      floatingActionButton: FloatingActionButton.extended(onPressed: () async { await context.push('/listing/new'); _key.currentState?.refresh(); }, icon: const Icon(Icons.add), label: const Text('Sell')),
      body: Column(children: [
        SizedBox(
          height: 52,
          child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8), children: [
            for (final (value, label) in _filters) Padding(padding: const EdgeInsets.only(right: 8), child: ChoiceChip(label: Text(label), selected: _status == value, onSelected: (_) => setState(() => _status = value))),
          ]),
        ),
        Expanded(
          child: PagedView<ListingSummary>(
            key: _key,
            resetKey: _status,
            fetch: (page) => api.myListings(_status, page),
            empty: const EmptyView(icon: Icons.sell_outlined, title: 'Nothing here', message: 'Your listings will appear here.'),
            itemBuilder: (c, l) => Card(
              child: InkWell(
                onTap: () => context.push('/listing/${l.id}'),
                child: Padding(
                  padding: const EdgeInsets.all(8),
                  child: Row(children: [
                    NetImage(l.thumbnailUrl, width: 84, height: 84, radius: 10),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        Text(l.title, maxLines: 2, overflow: TextOverflow.ellipsis),
                        const SizedBox(height: 2),
                        Text(formatMoney(l.price, l.currency), style: TextStyle(fontWeight: FontWeight.w700, color: Theme.of(context).colorScheme.primary)),
                        const SizedBox(height: 4),
                        Row(children: [StatusChip(l.status), const SizedBox(width: 8), Icon(Icons.visibility_outlined, size: 14, color: Theme.of(context).colorScheme.outline), Text(' ${l.viewCount}', style: Theme.of(context).textTheme.bodySmall)]),
                      ]),
                    ),
                    PopupMenuButton<String>(
                      tooltip: 'Listing actions',
                      onSelected: (v) => _action(l, v),
                      itemBuilder: (c) => [
                        if (l.status != 'SOLD' && l.status != 'SUSPENDED') const PopupMenuItem(value: 'edit', child: Text('Edit')),
                        if (l.status == 'ACTIVE') const PopupMenuItem(value: 'promote', child: Text('Promote')),
                        if (l.status == 'ACTIVE') const PopupMenuItem(value: 'sold', child: Text('Mark as sold')),
                        if (l.status == 'ACTIVE') const PopupMenuItem(value: 'draft', child: Text('Unpublish')),
                        if (l.status == 'EXPIRED' || l.status == 'SOLD' || l.status == 'DRAFT') const PopupMenuItem(value: 'relist', child: Text('Publish again')),
                        const PopupMenuItem(value: 'delete', child: Text('Delete')),
                      ],
                    ),
                  ]),
                ),
              ),
            ),
          ),
        ),
      ]),
    );
  }
}

// ------------------------------------------------------------------ seller profile

final publicUserProvider = FutureProvider.autoDispose.family<PublicUser, String>((ref, id) => ref.watch(apiProvider).publicUser(id));

class SellerProfileScreen extends ConsumerWidget {
  const SellerProfileScreen({super.key, required this.userId});
  final String userId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final user = ref.watch(publicUserProvider(userId));
    final me = ref.watch(sessionProvider).value;
    final api = ref.watch(apiProvider);
    return Scaffold(
      appBar: AppBar(
        actions: [
          if (me != null && me.id != userId)
            PopupMenuButton<String>(
              tooltip: 'More',
              onSelected: (v) async {
                if (v == 'report') {
                  context.push('/report?type=USER&userId=$userId');
                } else if (v == 'block') {
                  if (await confirm(context, title: 'Block this user?', message: 'You will no longer see each other\'s messages.', action: 'Block', destructive: true)) {
                    try {
                      await api.block(userId);
                      if (context.mounted) {
                        showInfo(context, 'User blocked.');
                        context.pop();
                      }
                    } catch (e) {
                      if (context.mounted) showError(context, e);
                    }
                  }
                }
              },
              itemBuilder: (c) => const [PopupMenuItem(value: 'report', child: Text('Report user')), PopupMenuItem(value: 'block', child: Text('Block user'))],
            ),
        ],
      ),
      body: AsyncView<PublicUser>(
        value: user,
        onRetry: () => ref.invalidate(publicUserProvider(userId)),
        builder: (u) => DefaultTabController(
          length: 2,
          child: Column(children: [
            _Header(user: u),
            const TabBar(tabs: [Tab(text: 'Listings'), Tab(text: 'Reviews')]),
            Expanded(
              child: TabBarView(children: [
                PagedView<ListingSummary>(
                  layout: PagedLayout.grid,
                  fetch: (page) => api.browse(ListingQuery(sellerId: userId), page),
                  itemBuilder: (c, l) => ListingCard(listing: l),
                  empty: const EmptyView(icon: Icons.storefront_outlined, title: 'No active listings'),
                ),
                PagedView<Review>(
                  fetch: (page) => api.reviews(userId, page),
                  empty: const EmptyView(icon: Icons.rate_review_outlined, title: 'No reviews yet'),
                  itemBuilder: (c, r) => Card(
                    child: Padding(
                      padding: const EdgeInsets.all(12),
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        Row(children: [
                          UserAvatar(url: r.reviewerImageUrl, name: r.reviewerName, radius: 16),
                          const SizedBox(width: 8),
                          Expanded(child: Text(r.reviewerName, style: Theme.of(context).textTheme.titleSmall)),
                          Text(timeAgo(r.createdAt), style: Theme.of(context).textTheme.bodySmall),
                        ]),
                        const SizedBox(height: 4),
                        RatingStars(rating: r.rating.toDouble()),
                        if (r.comment != null && r.comment!.isNotEmpty) Padding(padding: const EdgeInsets.only(top: 4), child: Text(r.comment!)),
                      ]),
                    ),
                  ),
                ),
              ]),
            ),
          ]),
        ),
      ),
    );
  }
}

class _Header extends StatelessWidget {
  const _Header({required this.user});
  final PublicUser user;

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.all(16),
      child: Row(children: [
        UserAvatar(url: user.business?.logoUrl ?? user.profileImageUrl, name: user.name, radius: 36),
        const SizedBox(width: 16),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: [Flexible(child: Text(user.name, style: t.textTheme.titleLarge, overflow: TextOverflow.ellipsis)), if (user.verified) const Padding(padding: EdgeInsets.only(left: 6), child: VerifiedBadge(size: 20))]),
            RatingStars(rating: user.ratingAverage, count: user.ratingCount),
            Text([if (user.cityName != null) user.cityName, 'Member since ${formatDate(user.memberSince)}'].join('  -  '), style: t.textTheme.bodySmall),
            if (user.business?.description != null || user.bio != null) Padding(padding: const EdgeInsets.only(top: 6), child: Text(user.business?.description ?? user.bio!, maxLines: 3, overflow: TextOverflow.ellipsis)),
          ]),
        ),
      ]),
    );
  }
}

// ------------------------------------------------------------------ promote a listing

class PromoteScreen extends ConsumerWidget {
  const PromoteScreen({super.key, required this.listingId});
  final String listingId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final packages = ref.watch(_packagesProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Promote listing')),
      body: AsyncView<List<PromoPackage>>(
        value: packages,
        onRetry: () => ref.invalidate(_packagesProvider),
        builder: (list) => list.isEmpty
            ? const EmptyView(icon: Icons.campaign_outlined, title: 'No promotion packages available')
            : ListView(padding: const EdgeInsets.all(16), children: [
                Text('Featured listings appear at the top of search results and the home page.', style: Theme.of(context).textTheme.bodyMedium),
                const SizedBox(height: 12),
                for (final p in list)
                  Card(
                    child: ListTile(
                      leading: const Icon(Icons.rocket_launch_outlined),
                      title: Text(p.name),
                      subtitle: Text('${p.durationDays} days${p.description == null ? '' : '\n${p.description}'}'),
                      isThreeLine: p.description != null,
                      trailing: Text(formatMoney(p.price, p.currency), style: const TextStyle(fontWeight: FontWeight.w700)),
                      onTap: () async {
                        try {
                          final promo = await ref.read(apiProvider).promote(listingId, p.id);
                          if (context.mounted) context.pushReplacement('/pay?purpose=PROMOTION&subjectId=${promo.id}&title=${Uri.encodeComponent(p.name)}');
                        } catch (e) {
                          if (context.mounted) showError(context, e);
                        }
                      },
                    ),
                  ),
              ]),
      ),
    );
  }
}

final _packagesProvider = FutureProvider.autoDispose<List<PromoPackage>>((ref) => ref.watch(apiProvider).promoPackages());
