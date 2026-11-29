import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/format.dart';
import '../../core/providers.dart';
import '../../core/widgets.dart';
import '../../models/models.dart';

final listingDetailProvider = FutureProvider.autoDispose.family<ListingDetail, String>((ref, id) {
  ref.watch(sessionProvider); // reload when the user signs in/out (favourite flag, owner flag)
  return ref.watch(apiProvider).listing(id);
});

class ListingDetailScreen extends ConsumerStatefulWidget {
  const ListingDetailScreen({super.key, required this.id});
  final String id;

  @override
  ConsumerState<ListingDetailScreen> createState() => _ListingDetailScreenState();
}

class _ListingDetailScreenState extends ConsumerState<ListingDetailScreen> {
  final _page = PageController();
  int _index = 0;
  bool? _favorite;

  @override
  void dispose() {
    _page.dispose();
    super.dispose();
  }

  bool _requireLogin() {
    if (ref.read(sessionProvider).value != null) return true;
    context.push('/login?from=/listing/${widget.id}');
    return false;
  }

  Future<void> _toggleFavorite(ListingDetail l) async {
    if (!_requireLogin()) return;
    final next = !(_favorite ?? l.favorite);
    setState(() => _favorite = next);
    try {
      final api = ref.read(apiProvider);
      next ? await api.addFavorite(l.id) : await api.removeFavorite(l.id);
    } catch (e) {
      if (mounted) {
        setState(() => _favorite = !next);
        showError(context, e);
      }
    }
  }

  Future<void> _message(ListingDetail l) async {
    if (!_requireLogin()) return;
    final result = await showModalBottomSheet<({String text, double? offer})>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (c) => _MessageSheet(listing: l),
    );
    if (result == null || !mounted) return;
    try {
      final conv = await ref.read(apiProvider).startConversation(l.id, result.text, offer: result.offer);
      if (mounted) context.push('/chat/${conv.id}');
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _buy(ListingDetail l) async {
    if (!_requireLogin()) return;
    final result = await showModalBottomSheet<({String method, double? price, String notes})>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (c) => _BuySheet(listing: l),
    );
    if (result == null || !mounted) return;
    try {
      final order = await ref.read(apiProvider).createOrder(l.id, result.method, price: result.price, notes: result.notes);
      if (mounted) {
        showInfo(context, 'Order sent to the seller.');
        context.push('/orders/${order.id}');
      }
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _ownerAction(ListingDetail l, String action) async {
    final api = ref.read(apiProvider);
    try {
      switch (action) {
        case 'edit':
          await context.push('/listing/${l.id}/edit');
          ref.invalidate(listingDetailProvider(l.id));
        case 'promote':
          context.push('/listing/${l.id}/promote');
        case 'sold':
          if (await confirm(context, title: 'Mark as sold?', message: 'Buyers who saved this item will be told it is gone.', action: 'Mark as sold')) {
            await api.setListingStatus(l.id, 'SOLD');
            ref.invalidate(listingDetailProvider(l.id));
          }
        case 'relist':
          await api.setListingStatus(l.id, 'ACTIVE');
          ref.invalidate(listingDetailProvider(l.id));
        case 'delete':
          if (await confirm(context, title: 'Delete this listing?', message: 'It will be removed from the marketplace.', action: 'Delete', destructive: true)) {
            await api.deleteListing(l.id);
            if (mounted) context.pop();
          }
      }
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final detail = ref.watch(listingDetailProvider(widget.id));
    return detail.when(
      loading: () => Scaffold(appBar: AppBar(), body: const LoadingView()),
      error: (e, _) => Scaffold(appBar: AppBar(), body: ErrorView(error: e, onRetry: () => ref.invalidate(listingDetailProvider(widget.id)))),
      data: (l) => _body(context, l),
    );
  }

  Widget _body(BuildContext context, ListingDetail l) {
    final t = Theme.of(context);
    final fav = _favorite ?? l.favorite;
    final seller = l.seller;
    final images = l.images;
    return Scaffold(
      appBar: AppBar(
        actions: [
          if (!l.owner) IconButton(tooltip: fav ? 'Remove from favorites' : 'Save to favorites', onPressed: () => _toggleFavorite(l), icon: Icon(fav ? Icons.favorite : Icons.favorite_border, color: fav ? Colors.red : null)),
          PopupMenuButton<String>(
            tooltip: 'More',
            onSelected: (v) {
              if (l.owner) {
                _ownerAction(l, v);
              } else if (v == 'report' && _requireLogin()) {
                context.push('/report?type=LISTING&listingId=${l.id}');
              } else if (v == 'copy') {
                Clipboard.setData(ClipboardData(text: l.title));
                showInfo(context, 'Title copied');
              }
            },
            itemBuilder: (c) => l.owner
                ? [
                    const PopupMenuItem(value: 'edit', child: Text('Edit')),
                    if (l.status == 'ACTIVE') const PopupMenuItem(value: 'promote', child: Text('Promote')),
                    if (l.status == 'ACTIVE') const PopupMenuItem(value: 'sold', child: Text('Mark as sold')),
                    if (l.status == 'EXPIRED' || l.status == 'SOLD' || l.status == 'DRAFT') const PopupMenuItem(value: 'relist', child: Text('Publish again')),
                    const PopupMenuItem(value: 'delete', child: Text('Delete')),
                  ]
                : const [PopupMenuItem(value: 'copy', child: Text('Copy title')), PopupMenuItem(value: 'report', child: Text('Report listing'))],
          ),
        ],
      ),
      body: ListView(children: [
        if (images.isEmpty)
          const SizedBox(height: 240, child: NetImage(null))
        else
          AspectRatio(
            aspectRatio: 4 / 3,
            child: Stack(children: [
              PageView.builder(
                controller: _page,
                itemCount: images.length,
                onPageChanged: (i) => setState(() => _index = i),
                itemBuilder: (c, i) => GestureDetector(
                  onTap: () => _openGallery(context, images, i),
                  child: NetImage(images[i].url, fit: BoxFit.cover, semanticLabel: '${l.title}, photo ${i + 1} of ${images.length}'),
                ),
              ),
              if (images.length > 1)
                Positioned(
                  bottom: 8,
                  left: 0,
                  right: 0,
                  child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                    for (var i = 0; i < images.length; i++) Container(margin: const EdgeInsets.all(3), width: 8, height: 8, decoration: BoxDecoration(shape: BoxShape.circle, color: i == _index ? t.colorScheme.primary : Colors.white70)),
                  ]),
                ),
            ]),
          ),
        Padding(
          padding: const EdgeInsets.all(16),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            if (l.owner && l.status != 'ACTIVE') ...[
              Row(children: [StatusChip(l.status), if (l.moderationNote != null) Expanded(child: Padding(padding: const EdgeInsets.only(left: 8), child: Text(l.moderationNote!, style: TextStyle(color: t.colorScheme.error))))]),
              const SizedBox(height: 12),
            ],
            Text(formatMoney(l.price, l.currency), style: t.textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.w800, color: t.colorScheme.primary)),
            const SizedBox(height: 4),
            Text(l.title, style: t.textTheme.titleLarge),
            const SizedBox(height: 12),
            Wrap(spacing: 8, runSpacing: 8, children: [
              if (l.condition != null) Chip(avatar: const Icon(Icons.verified_outlined, size: 18), label: Text(conditionLabel(l.condition))),
              if (l.negotiable) const Chip(avatar: Icon(Icons.handshake_outlined, size: 18), label: Text('Negotiable')),
              if (l.category != null) Chip(avatar: const Icon(Icons.category_outlined, size: 18), label: Text(l.category!.name)),
            ]),
            const SizedBox(height: 12),
            Row(children: [
              Icon(Icons.place_outlined, size: 18, color: t.colorScheme.outline),
              const SizedBox(width: 4),
              Expanded(child: Text(l.location.isEmpty ? (l.city?.name ?? '') : l.location)),
            ]),
            const SizedBox(height: 4),
            Text('Posted ${timeAgo(l.createdAt)}  -  ${l.viewCount} views  -  ${l.favoriteCount} saved', style: t.textTheme.bodySmall?.copyWith(color: t.colorScheme.outline)),
            const Divider(height: 32),
            Text('Description', style: t.textTheme.titleMedium),
            const SizedBox(height: 8),
            SelectableText(l.description),
            const Divider(height: 32),
            if (seller != null)
              Card(
                child: ListTile(
                  onTap: () => context.push('/seller/${seller.id}'),
                  leading: UserAvatar(url: seller.profileImageUrl, name: seller.name, radius: 24),
                  title: Row(children: [Flexible(child: Text(seller.name, overflow: TextOverflow.ellipsis)), if (seller.verified) const Padding(padding: EdgeInsets.only(left: 4), child: VerifiedBadge())]),
                  subtitle: Row(children: [RatingStars(rating: seller.ratingAverage, count: seller.ratingCount), if (seller.memberSince != null) Text('  -  Member since ${formatDate(seller.memberSince)}', style: t.textTheme.bodySmall)]),
                  trailing: const Icon(Icons.chevron_right),
                ),
              ),
            const SizedBox(height: 12),
            Container(
              padding: const EdgeInsets.all(12),
              decoration: BoxDecoration(color: t.colorScheme.tertiaryContainer.withValues(alpha: 0.5), borderRadius: BorderRadius.circular(12)),
              child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                const Icon(Icons.shield_outlined),
                const SizedBox(width: 12),
                Expanded(child: Text('Stay safe: meet in a public place, inspect the item before you pay, and never share your PIN or OTP. deMarket never asks you to pay outside the app\'s order flow.', style: t.textTheme.bodySmall)),
              ]),
            ),
            const SizedBox(height: 80),
          ]),
        ),
      ]),
      bottomNavigationBar: l.owner || l.status != 'ACTIVE'
          ? null
          : SafeArea(
              child: Padding(
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
                child: Row(children: [
                  Expanded(child: OutlinedButton.icon(onPressed: () => _message(l), icon: const Icon(Icons.chat_bubble_outline), label: const Text('Chat'))),
                  const SizedBox(width: 12),
                  Expanded(child: FilledButton.icon(onPressed: () => _buy(l), icon: const Icon(Icons.shopping_bag_outlined), label: const Text('Buy'))),
                ]),
              ),
            ),
    );
  }

  void _openGallery(BuildContext context, List<ListingImage> images, int start) {
    Navigator.of(context).push(MaterialPageRoute(
      fullscreenDialog: true,
      builder: (c) => Scaffold(
        backgroundColor: Colors.black,
        appBar: AppBar(backgroundColor: Colors.black, foregroundColor: Colors.white),
        body: PageView.builder(
          controller: PageController(initialPage: start),
          itemCount: images.length,
          itemBuilder: (c, i) => InteractiveViewer(child: Center(child: NetImage(images[i].url, fit: BoxFit.contain))),
        ),
      ),
    ));
  }
}

class _MessageSheet extends StatefulWidget {
  const _MessageSheet({required this.listing});
  final ListingDetail listing;

  @override
  State<_MessageSheet> createState() => _MessageSheetState();
}

class _MessageSheetState extends State<_MessageSheet> {
  late final _text = TextEditingController(text: 'Hi, is "${widget.listing.title}" still available?');
  final _offer = TextEditingController();

  @override
  void dispose() {
    _text.dispose();
    _offer.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: EdgeInsets.only(left: 16, right: 16, bottom: MediaQuery.of(context).viewInsets.bottom + 16),
      child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Text('Message the seller', style: Theme.of(context).textTheme.titleLarge),
        const SizedBox(height: 12),
        TextField(controller: _text, maxLines: 3, maxLength: 2000, decoration: const InputDecoration(labelText: 'Message')),
        if (widget.listing.negotiable) TextField(controller: _offer, keyboardType: const TextInputType.numberWithOptions(decimal: true), decoration: InputDecoration(labelText: 'Make an offer (optional)', prefixText: '${widget.listing.currency?.symbol ?? ''} ')),
        const SizedBox(height: 16),
        FilledButton(
          onPressed: () {
            final text = _text.text.trim();
            if (text.isEmpty) return;
            Navigator.pop(context, (text: text, offer: double.tryParse(_offer.text.trim())));
          },
          child: const Text('Send'),
        ),
      ]),
    );
  }
}

class _BuySheet extends StatefulWidget {
  const _BuySheet({required this.listing});
  final ListingDetail listing;

  @override
  State<_BuySheet> createState() => _BuySheetState();
}

class _BuySheetState extends State<_BuySheet> {
  String _method = 'COLLECTION';
  late final _price = TextEditingController(text: widget.listing.price.toString());
  final _notes = TextEditingController();

  @override
  void dispose() {
    _price.dispose();
    _notes.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l = widget.listing;
    return Padding(
      padding: EdgeInsets.only(left: 16, right: 16, bottom: MediaQuery.of(context).viewInsets.bottom + 16),
      child: SingleChildScrollView(
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Text('Place an order', style: Theme.of(context).textTheme.titleLarge),
          const SizedBox(height: 4),
          Text(l.title, maxLines: 2, overflow: TextOverflow.ellipsis),
          const SizedBox(height: 12),
          // Courier delivery (PLATFORM_DELIVERY) appears here once a courier partner is enabled for the country.
          RadioGroup<String>(
            groupValue: _method,
            onChanged: (v) => setState(() => _method = v ?? _method),
            child: Column(children: [
              for (final m in const ['COLLECTION', 'SELLER_DELIVERY']) RadioListTile<String>(contentPadding: EdgeInsets.zero, value: m, title: Text(deliveryMethodLabel(m))),
            ]),
          ),
          if (l.negotiable) TextField(controller: _price, keyboardType: const TextInputType.numberWithOptions(decimal: true), decoration: InputDecoration(labelText: 'Your price', prefixText: '${l.currency?.symbol ?? ''} ')),
          const SizedBox(height: 8),
          TextField(controller: _notes, maxLength: 500, decoration: const InputDecoration(labelText: 'Note to the seller (optional)')),
          const SizedBox(height: 4),
          Text('The seller must accept your order. You pay the seller directly - deMarket does not hold your money.', style: Theme.of(context).textTheme.bodySmall),
          const SizedBox(height: 12),
          FilledButton(
            onPressed: () => Navigator.pop(context, (method: _method, price: l.negotiable ? double.tryParse(_price.text.trim()) : null, notes: _notes.text.trim())),
            child: const Text('Send order'),
          ),
        ]),
      ),
    );
  }
}
