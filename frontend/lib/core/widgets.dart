import 'package:cached_network_image/cached_network_image.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../models/models.dart';
import 'format.dart';
import 'network/api_exception.dart';
import 'providers.dart';

// ---------------------------------------------------------------- feedback

void showError(BuildContext context, Object error) {
  final message = ApiException.from(error).message;
  ScaffoldMessenger.of(context)
    ..hideCurrentSnackBar()
    ..showSnackBar(SnackBar(content: Text(message), backgroundColor: Theme.of(context).colorScheme.error));
}

void showInfo(BuildContext context, String message) {
  ScaffoldMessenger.of(context)
    ..hideCurrentSnackBar()
    ..showSnackBar(SnackBar(content: Text(message)));
}

Future<bool> confirm(BuildContext context, {required String title, required String message, String action = 'Confirm', bool destructive = false}) async {
  final ok = await showDialog<bool>(
    context: context,
    builder: (c) => AlertDialog(
      title: Text(title),
      content: Text(message),
      actions: [
        TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
        FilledButton(
          style: destructive ? FilledButton.styleFrom(backgroundColor: Theme.of(c).colorScheme.error, minimumSize: const Size(88, 44)) : FilledButton.styleFrom(minimumSize: const Size(88, 44)),
          onPressed: () => Navigator.pop(c, true),
          child: Text(action),
        ),
      ],
    ),
  );
  return ok ?? false;
}

/// Asks for free text (a reason, a message). Returns null when cancelled.
Future<String?> askText(BuildContext context, {required String title, String? hint, String action = 'Send', int minLength = 1, int maxLength = 300}) {
  final controller = TextEditingController();
  return showDialog<String>(
    context: context,
    builder: (c) => AlertDialog(
      title: Text(title),
      content: TextField(controller: controller, autofocus: true, maxLines: 3, maxLength: maxLength, decoration: InputDecoration(hintText: hint)),
      actions: [
        TextButton(onPressed: () => Navigator.pop(c), child: const Text('Cancel')),
        FilledButton(
          style: FilledButton.styleFrom(minimumSize: const Size(88, 44)),
          onPressed: () {
            final text = controller.text.trim();
            if (text.length >= minLength) Navigator.pop(c, text);
          },
          child: Text(action),
        ),
      ],
    ),
  );
}

// ---------------------------------------------------------------- states

class LoadingView extends StatelessWidget {
  const LoadingView({super.key});
  @override
  Widget build(BuildContext context) => const Center(child: Padding(padding: EdgeInsets.all(32), child: CircularProgressIndicator()));
}

class ErrorView extends StatelessWidget {
  const ErrorView({super.key, required this.error, this.onRetry});
  final Object error;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) {
    final e = ApiException.from(error);
    return Center(
      child: Padding(
        padding: const EdgeInsets.all(32),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Icon(e.isNetwork ? Icons.wifi_off : Icons.error_outline, size: 48, color: Theme.of(context).colorScheme.outline),
          const SizedBox(height: 12),
          Text(e.message, textAlign: TextAlign.center),
          if (onRetry != null) ...[const SizedBox(height: 16), OutlinedButton.icon(style: OutlinedButton.styleFrom(minimumSize: const Size(140, 44)), onPressed: onRetry, icon: const Icon(Icons.refresh), label: const Text('Try again'))],
        ]),
      ),
    );
  }
}

class EmptyView extends StatelessWidget {
  const EmptyView({super.key, required this.icon, required this.title, this.message, this.action});
  final IconData icon;
  final String title;
  final String? message;
  final Widget? action;

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context);
    return Center(
      child: Padding(
        padding: const EdgeInsets.all(32),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Icon(icon, size: 56, color: t.colorScheme.outline),
          const SizedBox(height: 12),
          Text(title, style: t.textTheme.titleMedium, textAlign: TextAlign.center),
          if (message != null) ...[const SizedBox(height: 6), Text(message!, textAlign: TextAlign.center, style: t.textTheme.bodyMedium?.copyWith(color: t.colorScheme.onSurfaceVariant))],
          if (action != null) ...[const SizedBox(height: 16), action!],
        ]),
      ),
    );
  }
}

/// Renders an [AsyncValue] with consistent loading / error / retry handling.
class AsyncView<T> extends StatelessWidget {
  const AsyncView({super.key, required this.value, required this.builder, this.onRetry});
  final AsyncValue<T> value;
  final Widget Function(T data) builder;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) => value.when(
        data: builder,
        loading: () => const LoadingView(),
        error: (e, _) => ErrorView(error: e, onRetry: onRetry),
      );
}

/// Button that disables itself and shows a spinner while [onPressed] runs.
class BusyButton extends StatefulWidget {
  const BusyButton({super.key, required this.label, required this.onPressed, this.icon, this.outlined = false});
  final String label;
  final Future<void> Function()? onPressed;
  final IconData? icon;
  final bool outlined;

  @override
  State<BusyButton> createState() => _BusyButtonState();
}

class _BusyButtonState extends State<BusyButton> {
  bool _busy = false;

  Future<void> _tap() async {
    setState(() => _busy = true);
    try {
      await widget.onPressed!();
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final child = _busy
        ? const SizedBox(height: 22, width: 22, child: CircularProgressIndicator(strokeWidth: 2.5))
        : Row(mainAxisSize: MainAxisSize.min, children: [if (widget.icon != null) ...[Icon(widget.icon, size: 20), const SizedBox(width: 8)], Flexible(child: Text(widget.label, overflow: TextOverflow.ellipsis))]);
    final handler = (widget.onPressed == null || _busy) ? null : _tap;
    return widget.outlined ? OutlinedButton(onPressed: handler, child: child) : FilledButton(onPressed: handler, child: child);
  }
}

// ---------------------------------------------------------------- images & avatars

class NetImage extends StatelessWidget {
  const NetImage(this.url, {super.key, this.width, this.height, this.fit = BoxFit.cover, this.radius = 0, this.semanticLabel});
  final String? url;
  final double? width;
  final double? height;
  final BoxFit fit;
  final double radius;
  final String? semanticLabel;

  @override
  Widget build(BuildContext context) {
    final placeholder = Container(width: width, height: height, color: Theme.of(context).colorScheme.surfaceContainerHighest, child: Icon(Icons.image_outlined, color: Theme.of(context).colorScheme.outline));
    final Widget image = (url == null || url!.isEmpty)
        ? placeholder
        : CachedNetworkImage(
            imageUrl: url!,
            width: width,
            height: height,
            fit: fit,
            placeholder: (_, _) => placeholder,
            errorWidget: (_, _, _) => Container(width: width, height: height, color: Theme.of(context).colorScheme.surfaceContainerHighest, child: const Icon(Icons.broken_image_outlined)),
          );
    return Semantics(
      image: true,
      label: semanticLabel,
      child: radius > 0 ? ClipRRect(borderRadius: BorderRadius.circular(radius), child: image) : image,
    );
  }
}

class UserAvatar extends StatelessWidget {
  const UserAvatar({super.key, this.url, required this.name, this.radius = 20});
  final String? url;
  final String name;
  final double radius;

  @override
  Widget build(BuildContext context) {
    final initial = name.trim().isEmpty ? '?' : name.trim()[0].toUpperCase();
    return CircleAvatar(
      radius: radius,
      backgroundColor: Theme.of(context).colorScheme.primaryContainer,
      foregroundImage: (url == null || url!.isEmpty) ? null : CachedNetworkImageProvider(url!),
      child: Text(initial, style: TextStyle(fontSize: radius * 0.8, color: Theme.of(context).colorScheme.onPrimaryContainer)),
    );
  }
}

class VerifiedBadge extends StatelessWidget {
  const VerifiedBadge({super.key, this.size = 16});
  final double size;
  @override
  Widget build(BuildContext context) =>
      Tooltip(message: 'Verified seller', child: Icon(Icons.verified, size: size, color: Theme.of(context).colorScheme.primary, semanticLabel: 'Verified seller'));
}

class RatingStars extends StatelessWidget {
  const RatingStars({super.key, required this.rating, this.count, this.size = 16});
  final double rating;
  final int? count;
  final double size;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: 'Rated ${rating.toStringAsFixed(1)} out of 5${count == null ? '' : ' from $count reviews'}',
      excludeSemantics: true,
      child: Row(mainAxisSize: MainAxisSize.min, children: [
        Icon(Icons.star_rounded, size: size, color: const Color(0xFFE6A700)),
        const SizedBox(width: 2),
        Text(rating == 0 ? 'New' : rating.toStringAsFixed(1), style: Theme.of(context).textTheme.bodySmall),
        if (count != null && count! > 0) Text(' ($count)', style: Theme.of(context).textTheme.bodySmall?.copyWith(color: Theme.of(context).colorScheme.outline)),
      ]),
    );
  }
}

class StatusChip extends StatelessWidget {
  const StatusChip(this.status, {super.key});
  final String status;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final (bg, fg) = switch (status) {
      'ACTIVE' || 'COMPLETED' || 'SUCCESSFUL' || 'DELIVERED' || 'VERIFIED' || 'CONFIRMED' => (scheme.primaryContainer, scheme.onPrimaryContainer),
      'PENDING' || 'PENDING_MODERATION' || 'PROCESSING' || 'QUOTED' || 'REQUESTED' || 'AWAITING_COLLECTION' || 'IN_TRANSIT' || 'OUT_FOR_DELIVERY' || 'COLLECTED' => (scheme.tertiaryContainer, scheme.onTertiaryContainer),
      'REJECTED' || 'FAILED' || 'CANCELLED' || 'DISPUTED' || 'SUSPENDED' || 'EXPIRED' || 'DELETED' => (scheme.errorContainer, scheme.onErrorContainer),
      _ => (scheme.surfaceContainerHighest, scheme.onSurfaceVariant),
    };
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(20)),
      child: Text(titleCase(status), style: Theme.of(context).textTheme.labelSmall?.copyWith(color: fg, fontWeight: FontWeight.w600)),
    );
  }
}

// ---------------------------------------------------------------- listing card

class ListingCard extends ConsumerStatefulWidget {
  const ListingCard({super.key, required this.listing, this.showStatus = false});
  final ListingSummary listing;
  final bool showStatus;

  @override
  ConsumerState<ListingCard> createState() => _ListingCardState();
}

class _ListingCardState extends ConsumerState<ListingCard> {
  late bool _fav = widget.listing.favorite;

  Future<void> _toggle() async {
    final user = ref.read(sessionProvider).value;
    if (user == null) {
      context.push('/login');
      return;
    }
    final next = !_fav;
    setState(() => _fav = next); // optimistic
    try {
      final api = ref.read(apiProvider);
      next ? await api.addFavorite(widget.listing.id) : await api.removeFavorite(widget.listing.id);
    } catch (e) {
      if (mounted) {
        setState(() => _fav = !next);
        showError(context, e);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l = widget.listing;
    final t = Theme.of(context);
    return Card(
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: () => context.push('/listing/${l.id}'),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Expanded(
            child: Stack(fit: StackFit.expand, children: [
              NetImage(l.thumbnailUrl, semanticLabel: l.title),
              if (l.featured)
                Positioned(
                  left: 8,
                  top: 8,
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                    decoration: BoxDecoration(color: t.colorScheme.secondary, borderRadius: BorderRadius.circular(6)),
                    child: Text('Featured', style: t.textTheme.labelSmall?.copyWith(color: t.colorScheme.onSecondary, fontWeight: FontWeight.w700)),
                  ),
                ),
              Positioned(
                right: 4,
                top: 4,
                child: IconButton.filledTonal(
                  tooltip: _fav ? 'Remove from favorites' : 'Save to favorites',
                  onPressed: _toggle,
                  icon: Icon(_fav ? Icons.favorite : Icons.favorite_border, color: _fav ? Colors.red : null, size: 20),
                ),
              ),
            ]),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(10, 8, 10, 10),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(formatMoney(l.price, l.currency), style: t.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w700, color: t.colorScheme.primary)),
              const SizedBox(height: 2),
              Text(l.title, maxLines: 2, overflow: TextOverflow.ellipsis, style: t.textTheme.bodyMedium),
              const SizedBox(height: 4),
              Row(children: [
                Icon(Icons.place_outlined, size: 14, color: t.colorScheme.outline),
                const SizedBox(width: 2),
                Expanded(child: Text(l.distanceKm != null ? '${distanceLabel(l.distanceKm)} away' : l.location, maxLines: 1, overflow: TextOverflow.ellipsis, style: t.textTheme.bodySmall?.copyWith(color: t.colorScheme.outline))),
                if (l.sellerVerified) const VerifiedBadge(size: 14),
              ]),
              if (widget.showStatus) ...[const SizedBox(height: 6), StatusChip(l.status)],
            ]),
          ),
        ]),
      ),
    );
  }
}

// ---------------------------------------------------------------- pagination

enum PagedLayout { list, grid }

/// Infinite-scrolling list or grid with pull-to-refresh. Changing [resetKey] restarts from page 0.
class PagedView<T> extends StatefulWidget {
  const PagedView({
    super.key,
    required this.fetch,
    required this.itemBuilder,
    this.layout = PagedLayout.list,
    this.empty,
    this.resetKey,
    this.header,
    this.padding = const EdgeInsets.all(12),
  });

  final Future<PageData<T>> Function(int page) fetch;
  final Widget Function(BuildContext context, T item) itemBuilder;
  final PagedLayout layout;
  final Widget? empty;
  final Object? resetKey;
  final Widget? header;
  final EdgeInsets padding;

  @override
  State<PagedView<T>> createState() => PagedViewState<T>();
}

class PagedViewState<T> extends State<PagedView<T>> {
  final _items = <T>[];
  final _scroll = ScrollController();
  int _page = 0;
  bool _loading = false;
  bool _hasNext = true;
  Object? _error;
  int _generation = 0;

  @override
  void initState() {
    super.initState();
    _scroll.addListener(() {
      if (_scroll.position.pixels > _scroll.position.maxScrollExtent - 400) _load();
    });
    _load();
  }

  @override
  void didUpdateWidget(PagedView<T> oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.resetKey != widget.resetKey) refresh();
  }

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  Future<void> refresh() {
    _generation++;
    _items.clear();
    _page = 0;
    _hasNext = true;
    _error = null;
    _loading = false;
    if (mounted) setState(() {});
    return _load();
  }

  Future<void> _load() async {
    if (_loading || !_hasNext) return;
    final gen = _generation;
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final result = await widget.fetch(_page);
      if (!mounted || gen != _generation) return;
      setState(() {
        _items.addAll(result.items);
        _hasNext = result.hasNext;
        _page++;
        _loading = false;
      });
    } catch (e) {
      if (!mounted || gen != _generation) return;
      setState(() {
        _error = e;
        _loading = false;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    if (_items.isEmpty && _loading) return const LoadingView();
    if (_items.isEmpty && _error != null) return ErrorView(error: _error!, onRetry: refresh);
    if (_items.isEmpty && !_hasNext) {
      return widget.header == null
          ? (widget.empty ?? const EmptyView(icon: Icons.inbox_outlined, title: 'Nothing here yet'))
          : ListView(children: [widget.header!, SizedBox(height: 280, child: widget.empty ?? const EmptyView(icon: Icons.inbox_outlined, title: 'Nothing here yet'))]);
    }
    final footer = SliverToBoxAdapter(
      child: _loading
          ? const Padding(padding: EdgeInsets.all(16), child: Center(child: CircularProgressIndicator()))
          : _error != null
              ? Padding(padding: const EdgeInsets.all(8), child: TextButton.icon(onPressed: _load, icon: const Icon(Icons.refresh), label: const Text('Could not load more - retry')))
              : const SizedBox(height: 24),
    );
    return RefreshIndicator(
      onRefresh: refresh,
      child: CustomScrollView(
        controller: _scroll,
        physics: const AlwaysScrollableScrollPhysics(),
        slivers: [
          if (widget.header != null) SliverToBoxAdapter(child: widget.header),
          SliverPadding(
            padding: widget.padding,
            sliver: widget.layout == PagedLayout.grid
                ? SliverGrid(
                    gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(maxCrossAxisExtent: 240, childAspectRatio: 0.68, crossAxisSpacing: 10, mainAxisSpacing: 10),
                    delegate: SliverChildBuilderDelegate((c, i) => widget.itemBuilder(c, _items[i]), childCount: _items.length),
                  )
                : SliverList.separated(
                    itemCount: _items.length,
                    itemBuilder: (c, i) => widget.itemBuilder(c, _items[i]),
                    separatorBuilder: (_, _) => const SizedBox(height: 8),
                  ),
          ),
          footer,
        ],
      ),
    );
  }
}

/// Section title with an optional "See all" link.
class SectionHeader extends StatelessWidget {
  const SectionHeader(this.title, {super.key, this.onSeeAll});
  final String title;
  final VoidCallback? onSeeAll;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 16, 8, 4),
        child: Row(children: [
          Expanded(child: Text(title, style: Theme.of(context).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w700))),
          if (onSeeAll != null) TextButton(onPressed: onSeeAll, child: const Text('See all')),
        ]),
      );
}

/// Maps a field error returned by the backend to the matching form field.
String? fieldError(ApiException? e, String field) => e?.fieldErrors[field];
