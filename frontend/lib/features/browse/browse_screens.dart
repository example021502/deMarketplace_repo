import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/api/api.dart';
import '../../core/device_location.dart';
import '../../core/format.dart';
import '../../core/providers.dart';
import '../../core/widgets.dart';
import '../../models/models.dart';
import '../common/category_picker.dart';

final _homeAdsProvider = FutureProvider.autoDispose<List<Ad>>((ref) async {
  try {
    return await ref.watch(apiProvider).ads('HOME_BANNER');
  } catch (_) {
    return const []; // ads are decoration - never block the home page
  }
});

// ------------------------------------------------------------------ home

class HomeScreen extends ConsumerWidget {
  const HomeScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final unread = ref.watch(unreadNotificationsProvider).value ?? 0;
    final api = ref.watch(apiProvider);
    return Scaffold(
      appBar: AppBar(
        title: Text('deMarket', style: TextStyle(fontWeight: FontWeight.w800, color: Theme.of(context).colorScheme.primary)),
        actions: [
          IconButton(
            tooltip: 'Notifications',
            onPressed: () => context.push('/notifications'),
            icon: Badge(isLabelVisible: unread > 0, label: Text('$unread'), child: const Icon(Icons.notifications_outlined)),
          ),
        ],
      ),
      body: PagedView<ListingSummary>(
        layout: PagedLayout.grid,
        resetKey: ref.watch(sessionProvider).value?.id,
        fetch: (page) => api.browse(const ListingQuery(), page),
        itemBuilder: (c, l) => ListingCard(listing: l),
        header: const _HomeHeader(),
        empty: const EmptyView(icon: Icons.storefront_outlined, title: 'No listings yet', message: 'Be the first to sell something in your area.'),
      ),
    );
  }
}

class _HomeHeader extends ConsumerWidget {
  const _HomeHeader();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final cats = ref.watch(categoriesProvider);
    final ads = ref.watch(_homeAdsProvider).value ?? const <Ad>[];
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Padding(
        padding: const EdgeInsets.fromLTRB(16, 4, 16, 8),
        child: Semantics(
          button: true,
          label: 'Search listings',
          child: InkWell(
            borderRadius: BorderRadius.circular(28),
            onTap: () => context.push('/search'),
            child: Ink(
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
              decoration: BoxDecoration(color: Theme.of(context).colorScheme.surfaceContainerHighest, borderRadius: BorderRadius.circular(28)),
              child: Row(children: [
                const Icon(Icons.search),
                const SizedBox(width: 12),
                Expanded(child: Text('Search phones, cars, furniture...', style: TextStyle(color: Theme.of(context).colorScheme.onSurfaceVariant))),
                IconButton(tooltip: 'Items near me', visualDensity: VisualDensity.compact, onPressed: () => context.push('/nearby'), icon: const Icon(Icons.near_me_outlined)),
              ]),
            ),
          ),
        ),
      ),
      SizedBox(
        height: 96,
        child: cats.when(
          loading: () => const Center(child: LinearProgressIndicator()),
          error: (e, _) => Center(child: TextButton(onPressed: () => ref.invalidate(categoriesProvider), child: const Text('Could not load categories - retry'))),
          data: (list) => ListView.separated(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: 12),
            itemCount: list.length,
            separatorBuilder: (_, _) => const SizedBox(width: 4),
            itemBuilder: (c, i) => _CategoryTile(category: list[i]),
          ),
        ),
      ),
      if (ads.isNotEmpty) _AdBanner(ad: ads.first),
      const SectionHeader('Fresh recommendations'),
    ]);
  }
}

class _CategoryTile extends StatelessWidget {
  const _CategoryTile({required this.category});
  final Category category;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      borderRadius: BorderRadius.circular(12),
      onTap: () => context.push('/category/${category.id}', extra: category.name),
      child: SizedBox(
        width: 80,
        child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
          CircleAvatar(radius: 26, backgroundColor: Theme.of(context).colorScheme.primaryContainer, child: Icon(categoryIcon(category.icon), color: Theme.of(context).colorScheme.onPrimaryContainer)),
          const SizedBox(height: 6),
          Text(category.name, maxLines: 2, textAlign: TextAlign.center, overflow: TextOverflow.ellipsis, style: Theme.of(context).textTheme.labelSmall),
        ]),
      ),
    );
  }
}

class _AdBanner extends ConsumerWidget {
  const _AdBanner({required this.ad});
  final Ad ad;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 0),
      child: Semantics(
        button: true,
        label: 'Advertisement',
        child: InkWell(
          borderRadius: BorderRadius.circular(14),
          onTap: () async {
            ref.read(apiProvider).adClick(ad.id).ignore();
            final uri = Uri.tryParse(ad.targetUrl);
            if (uri != null && uri.scheme == 'https') await launchUrl(uri, mode: LaunchMode.externalApplication);
          },
          child: Stack(children: [
            NetImage(ad.imageUrl, height: 120, width: double.infinity, radius: 14),
            Positioned(left: 8, top: 8, child: Container(padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2), color: Colors.black54, child: const Text('Ad', style: TextStyle(color: Colors.white, fontSize: 11)))),
          ]),
        ),
      ),
    );
  }
}

// ------------------------------------------------------------------ category

class CategoryScreen extends ConsumerWidget {
  const CategoryScreen({super.key, required this.categoryId, this.name});
  final int categoryId;
  final String? name;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final api = ref.watch(apiProvider);
    final cats = ref.watch(categoriesProvider).value ?? const <Category>[];
    final self = _find(cats, categoryId);
    final children = self?.children ?? const <Category>[];
    return Scaffold(
      appBar: AppBar(
        title: Text(name ?? self?.name ?? 'Category'),
        actions: [IconButton(tooltip: 'Search in this category', icon: const Icon(Icons.search), onPressed: () => context.push('/search', extra: ListingQuery(categoryId: categoryId)))],
      ),
      body: PagedView<ListingSummary>(
        layout: PagedLayout.grid,
        resetKey: categoryId,
        fetch: (page) => api.browse(ListingQuery(categoryId: categoryId), page),
        itemBuilder: (c, l) => ListingCard(listing: l),
        header: children.isEmpty
            ? null
            : SizedBox(
                height: 56,
                child: ListView.separated(
                  scrollDirection: Axis.horizontal,
                  padding: const EdgeInsets.all(8),
                  itemCount: children.length,
                  separatorBuilder: (_, _) => const SizedBox(width: 8),
                  itemBuilder: (c, i) => ActionChip(label: Text(children[i].name), onPressed: () => context.push('/category/${children[i].id}', extra: children[i].name)),
                ),
              ),
        empty: const EmptyView(icon: Icons.category_outlined, title: 'No listings in this category yet'),
      ),
    );
  }

  static Category? _find(List<Category> list, int id) {
    for (final c in list) {
      if (c.id == id) return c;
      final child = _find(c.children, id);
      if (child != null) return child;
    }
    return null;
  }
}

// ------------------------------------------------------------------ search

class SearchScreen extends ConsumerStatefulWidget {
  const SearchScreen({super.key, this.initial = const ListingQuery(), this.nearMe = false});
  final ListingQuery initial;
  final bool nearMe;

  @override
  ConsumerState<SearchScreen> createState() => _SearchScreenState();
}

class _SearchScreenState extends ConsumerState<SearchScreen> {
  late ListingQuery _query = widget.initial;
  late final _text = TextEditingController(text: widget.initial.q);
  final _focus = FocusNode();
  Timer? _debounce;
  List<String> _suggestions = const [];
  bool _typing = false;

  @override
  void initState() {
    super.initState();
    if (widget.nearMe) WidgetsBinding.instance.addPostFrameCallback((_) => _useLocation());
    if (widget.initial.q == null && !widget.nearMe) _typing = true;
    _focus.addListener(() => setState(() => _typing = _focus.hasFocus));
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _text.dispose();
    _focus.dispose();
    super.dispose();
  }

  void _onChanged(String value) {
    _debounce?.cancel();
    if (value.trim().length < 2) {
      setState(() => _suggestions = const []);
      return;
    }
    _debounce = Timer(const Duration(milliseconds: 300), () async {
      try {
        final s = await ref.read(apiProvider).suggestions(value.trim());
        if (mounted) setState(() => _suggestions = s);
      } catch (_) {}
    });
  }

  void _submit(String value) {
    _focus.unfocus();
    setState(() {
      _query = _query.copyWith(q: value.trim());
      _suggestions = const [];
      _typing = false;
    });
  }

  Future<void> _useLocation() async {
    try {
      final pos = await currentPosition();
      if (mounted) setState(() => _query = _query.withNearby(pos.lat, pos.lng, radiusKm: 50));
    } catch (e) {
      if (mounted) showInfo(context, '$e');
    }
  }

  Future<void> _openFilters() async {
    final result = await showModalBottomSheet<ListingQuery>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (c) => _FilterSheet(initial: _query),
    );
    if (result != null) setState(() => _query = result);
  }

  @override
  Widget build(BuildContext context) {
    final api = ref.watch(apiProvider);
    final filters = _query.activeFilters;
    return Scaffold(
      appBar: AppBar(
        titleSpacing: 0,
        title: TextField(
          controller: _text,
          focusNode: _focus,
          autofocus: widget.initial.q == null && !widget.nearMe,
          textInputAction: TextInputAction.search,
          onChanged: _onChanged,
          onSubmitted: _submit,
          decoration: InputDecoration(
            hintText: 'Search listings',
            border: InputBorder.none,
            enabledBorder: InputBorder.none,
            focusedBorder: InputBorder.none,
            suffixIcon: _text.text.isEmpty ? null : IconButton(tooltip: 'Clear', icon: const Icon(Icons.close), onPressed: () {
              _text.clear();
              _submit('');
            }),
          ),
        ),
        actions: [
          IconButton(
            tooltip: 'Filters',
            onPressed: _openFilters,
            icon: Badge(isLabelVisible: filters > 0, label: Text('$filters'), child: const Icon(Icons.tune)),
          ),
        ],
      ),
      body: _typing && _suggestions.isNotEmpty
          ? ListView(children: [for (final s in _suggestions) ListTile(leading: const Icon(Icons.search), title: Text(s), onTap: () { _text.text = s; _submit(s); })])
          : Column(children: [
              SizedBox(
                height: 52,
                child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8), children: [
                  FilterChip(
                    avatar: const Icon(Icons.near_me, size: 18),
                    label: Text(_query.isNearby ? 'Near me' : 'Near me'),
                    selected: _query.isNearby,
                    onSelected: (v) => v ? _useLocation() : setState(() => _query = _query.withNearby(null, null)),
                  ),
                  const SizedBox(width: 8),
                  for (final (value, label) in const [('newest', 'Newest'), ('price_asc', 'Price: low to high'), ('price_desc', 'Price: high to low')]) ...[
                    ChoiceChip(label: Text(label), selected: (_query.sort ?? 'newest') == value && !_query.isNearby, onSelected: (_) => setState(() => _query = _query.withNearby(null, null).copyWith(sort: value))),
                    const SizedBox(width: 8),
                  ],
                ]),
              ),
              Expanded(
                child: PagedView<ListingSummary>(
                  layout: PagedLayout.grid,
                  resetKey: _query,
                  fetch: (page) => api.search(_query, page),
                  itemBuilder: (c, l) => ListingCard(listing: l),
                  empty: EmptyView(
                    icon: Icons.search_off,
                    title: 'No results',
                    message: 'Try different words or remove some filters.',
                    action: filters > 0 ? OutlinedButton(style: OutlinedButton.styleFrom(minimumSize: const Size(160, 44)), onPressed: () => setState(() => _query = ListingQuery(q: _query.q)), child: const Text('Clear filters')) : null,
                  ),
                ),
              ),
            ]),
    );
  }
}

class _FilterSheet extends ConsumerStatefulWidget {
  const _FilterSheet({required this.initial});
  final ListingQuery initial;

  @override
  ConsumerState<_FilterSheet> createState() => _FilterSheetState();
}

class _FilterSheetState extends ConsumerState<_FilterSheet> {
  late int? _category = widget.initial.categoryId;
  String? _categoryPath;
  late final _min = TextEditingController(text: widget.initial.minPrice?.toString() ?? '');
  late final _max = TextEditingController(text: widget.initial.maxPrice?.toString() ?? '');
  late final Set<String> _conditions = {...widget.initial.conditions};
  late bool _negotiable = widget.initial.negotiable == true;

  @override
  void dispose() {
    _min.dispose();
    _max.dispose();
    super.dispose();
  }

  ListingQuery _build() {
    final base = widget.initial;
    return ListingQuery(
      q: base.q,
      categoryId: _category,
      minPrice: double.tryParse(_min.text.trim()),
      maxPrice: double.tryParse(_max.text.trim()),
      conditions: _conditions.toList(),
      cityId: base.cityId,
      sort: base.sort,
      lat: base.lat,
      lng: base.lng,
      radiusKm: base.radiusKm,
      sellerId: base.sellerId,
      negotiable: _negotiable ? true : null,
    );
  }

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: EdgeInsets.only(left: 16, right: 16, bottom: MediaQuery.of(context).viewInsets.bottom + 16),
      child: SingleChildScrollView(
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
          Text('Filters', style: Theme.of(context).textTheme.titleLarge),
          const SizedBox(height: 12),
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: const Icon(Icons.category_outlined),
            title: Text(_category == null ? 'All categories' : (_categoryPath ?? 'Selected category')),
            trailing: _category == null ? const Icon(Icons.chevron_right) : IconButton(tooltip: 'Clear category', icon: const Icon(Icons.close), onPressed: () => setState(() => _category = null)),
            onTap: () async {
              final c = await pickCategory(context);
              if (c != null) setState(() { _category = c.id; _categoryPath = c.path; });
            },
          ),
          const SizedBox(height: 8),
          Text('Price', style: Theme.of(context).textTheme.titleSmall),
          const SizedBox(height: 8),
          Row(children: [
            Expanded(child: TextField(controller: _min, keyboardType: const TextInputType.numberWithOptions(decimal: true), decoration: const InputDecoration(labelText: 'Min'))),
            const SizedBox(width: 12),
            Expanded(child: TextField(controller: _max, keyboardType: const TextInputType.numberWithOptions(decimal: true), decoration: const InputDecoration(labelText: 'Max'))),
          ]),
          const SizedBox(height: 16),
          Text('Condition', style: Theme.of(context).textTheme.titleSmall),
          Wrap(spacing: 8, children: [
            for (final c in conditions) FilterChip(label: Text(conditionLabel(c)), selected: _conditions.contains(c), onSelected: (v) => setState(() => v ? _conditions.add(c) : _conditions.remove(c))),
          ]),
          SwitchListTile(contentPadding: EdgeInsets.zero, title: const Text('Negotiable only'), value: _negotiable, onChanged: (v) => setState(() => _negotiable = v)),
          const SizedBox(height: 8),
          Row(children: [
            Expanded(child: OutlinedButton(onPressed: () => Navigator.pop(context, ListingQuery(q: widget.initial.q, sort: widget.initial.sort, lat: widget.initial.lat, lng: widget.initial.lng, radiusKm: widget.initial.radiusKm)), child: const Text('Reset'))),
            const SizedBox(width: 12),
            Expanded(child: FilledButton(onPressed: () => Navigator.pop(context, _build()), child: const Text('Show results'))),
          ]),
        ]),
      ),
    );
  }
}
