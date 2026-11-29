import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';

import '../../core/format.dart';
import '../../core/network/api_exception.dart';
import '../../core/providers.dart';
import '../../core/widgets.dart';
import '../../models/models.dart';
import '../auth/auth_screens.dart' show validatePassword, passwordHint;
import '../common/location_picker.dart';

// ------------------------------------------------------------------ profile tab

class ProfileScreen extends ConsumerWidget {
  const ProfileScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final user = ref.watch(sessionProvider).value;
    if (user == null) {
      return Scaffold(
        appBar: AppBar(title: const Text('Account')),
        body: EmptyView(
          icon: Icons.person_outline,
          title: 'Welcome to deMarket',
          message: 'Sign in to sell, save items and chat with sellers.',
          action: Column(mainAxisSize: MainAxisSize.min, children: [
            FilledButton(style: FilledButton.styleFrom(minimumSize: const Size(200, 48)), onPressed: () => context.push('/login'), child: const Text('Sign in')),
            const SizedBox(height: 8),
            OutlinedButton(style: OutlinedButton.styleFrom(minimumSize: const Size(200, 48)), onPressed: () => context.push('/register'), child: const Text('Create an account')),
          ]),
        ),
      );
    }
    Widget tile(IconData icon, String title, String route, {String? subtitle}) => ListTile(leading: Icon(icon), title: Text(title), subtitle: subtitle == null ? null : Text(subtitle), trailing: const Icon(Icons.chevron_right), onTap: () => context.push(route));
    return Scaffold(
      appBar: AppBar(title: const Text('Account')),
      body: ListView(children: [
        ListTile(
          contentPadding: const EdgeInsets.all(16),
          leading: UserAvatar(url: user.profileImageUrl, name: user.displayName, radius: 32),
          title: Text(user.business?.name ?? user.displayName, style: Theme.of(context).textTheme.titleLarge),
          subtitle: Text(user.email ?? user.phoneNumber ?? ''),
          trailing: IconButton(tooltip: 'View public profile', icon: const Icon(Icons.open_in_new), onPressed: () => context.push('/seller/${user.id}')),
          onTap: () => context.push('/edit-profile'),
        ),
        const Divider(height: 1),
        tile(Icons.sell_outlined, 'My listings', '/my-listings'),
        tile(Icons.favorite_border, 'Saved items', '/favorites'),
        tile(Icons.receipt_long_outlined, 'Orders', '/orders'),
        tile(Icons.payments_outlined, 'Payment history', '/payments'),
        if (user.isBusiness) ...[
          const Divider(),
          tile(Icons.store_outlined, 'Business profile', '/business', subtitle: user.business == null ? 'Set up your shop' : titleCase(user.business!.verificationStatus)),
          tile(Icons.workspace_premium_outlined, 'Plans & subscriptions', '/plans'),
          tile(Icons.insights_outlined, 'Sales analytics', '/analytics'),
        ],
        const Divider(),
        tile(Icons.person_outline, 'Edit profile', '/edit-profile'),
        tile(Icons.settings_outlined, 'Settings', '/settings'),
        if (user.isStaff)
          const ListTile(leading: Icon(Icons.admin_panel_settings_outlined), title: Text('Administration'), subtitle: Text('Use the web admin console with this account.')),
        ListTile(
          leading: Icon(Icons.logout, color: Theme.of(context).colorScheme.error),
          title: Text('Sign out', style: TextStyle(color: Theme.of(context).colorScheme.error)),
          onTap: () async {
            if (await confirm(context, title: 'Sign out?', message: 'You can sign back in at any time.', action: 'Sign out')) {
              await ref.read(sessionProvider.notifier).logout();
              if (context.mounted) context.go('/home');
            }
          },
        ),
      ]),
    );
  }
}

// ------------------------------------------------------------------ edit profile

class EditProfileScreen extends ConsumerStatefulWidget {
  const EditProfileScreen({super.key});

  @override
  ConsumerState<EditProfileScreen> createState() => _EditProfileScreenState();
}

class _EditProfileScreenState extends ConsumerState<EditProfileScreen> {
  final _form = GlobalKey<FormState>();
  late final AppUser _user = ref.read(sessionProvider).value!;
  late final _first = TextEditingController(text: _user.firstName);
  late final _last = TextEditingController(text: _user.lastName);
  late final _display = TextEditingController(text: _user.displayName);
  late final _bio = TextEditingController(text: _user.bio);
  LocationSelection? _loc;
  bool _changePlace = false;
  ApiException? _error;

  @override
  void dispose() {
    for (final c in [_first, _last, _display, _bio]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _avatar() async {
    final file = await ImagePicker().pickImage(source: ImageSource.gallery, maxWidth: 800, imageQuality: 85);
    if (file == null) return;
    try {
      final updated = await ref.read(apiProvider).updateAvatar(file);
      ref.read(sessionProvider.notifier).setUser(updated);
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    setState(() => _error = null);
    try {
      final updated = await ref.read(apiProvider).updateMe({
        'firstName': _first.text.trim(),
        'lastName': _last.text.trim(),
        'displayName': _display.text.trim(),
        'bio': _bio.text.trim(),
        if (_changePlace && _loc?.cityId != null) ...{'countryId': _loc!.countryId, 'cityId': _loc!.cityId},
      });
      ref.read(sessionProvider.notifier).setUser(updated);
      if (mounted) {
        showInfo(context, 'Profile saved.');
        context.pop();
      }
    } catch (e) {
      if (mounted) setState(() => _error = ApiException.from(e));
    }
  }

  @override
  Widget build(BuildContext context) {
    final user = ref.watch(sessionProvider).value ?? _user;
    final fe = _error?.fieldErrors ?? const {};
    return Scaffold(
      appBar: AppBar(title: const Text('Edit profile')),
      body: Form(
        key: _form,
        child: ListView(padding: const EdgeInsets.all(16), children: [
          Center(
            child: Stack(children: [
              UserAvatar(url: user.profileImageUrl, name: user.displayName, radius: 48),
              Positioned(right: 0, bottom: 0, child: IconButton.filled(tooltip: 'Change photo', onPressed: _avatar, icon: const Icon(Icons.camera_alt, size: 18))),
            ]),
          ),
          const SizedBox(height: 16),
          Row(children: [
            Expanded(child: TextFormField(controller: _first, decoration: InputDecoration(labelText: 'First name', errorText: fe['firstName']), validator: (v) => (v == null || v.trim().isEmpty) ? 'Required' : null)),
            const SizedBox(width: 12),
            Expanded(child: TextFormField(controller: _last, decoration: InputDecoration(labelText: 'Last name', errorText: fe['lastName']), validator: (v) => (v == null || v.trim().isEmpty) ? 'Required' : null)),
          ]),
          const SizedBox(height: 12),
          TextFormField(controller: _display, decoration: InputDecoration(labelText: 'Display name', errorText: fe['displayName']), validator: (v) => (v == null || v.trim().length < 2) ? 'At least 2 characters' : null),
          const SizedBox(height: 12),
          TextFormField(controller: _bio, maxLines: 3, maxLength: 500, decoration: InputDecoration(labelText: 'About you', alignLabelWithHint: true, errorText: fe['bio'])),
          const SizedBox(height: 8),
          ListTile(contentPadding: EdgeInsets.zero, leading: const Icon(Icons.mail_outline), title: Text(user.email ?? 'No e-mail'), subtitle: Text(user.emailVerified ? 'Verified' : 'Not verified')),
          ListTile(contentPadding: EdgeInsets.zero, leading: const Icon(Icons.phone_outlined), title: Text(user.phoneNumber ?? 'No phone number'), subtitle: Text(user.phoneVerified ? 'Verified' : 'Not verified')),
          if (!_changePlace)
            ListTile(contentPadding: EdgeInsets.zero, leading: const Icon(Icons.place_outlined), title: Text([user.cityName, user.countryName].whereType<String>().join(', ').ifEmpty('No location set')), trailing: TextButton(onPressed: () => setState(() => _changePlace = true), child: const Text('Change')))
          else
            LocationPicker(onChanged: (l) => _loc = l),
          if (_error != null && fe.isEmpty) Padding(padding: const EdgeInsets.only(top: 8), child: Text(_error!.message, style: TextStyle(color: Theme.of(context).colorScheme.error))),
          const SizedBox(height: 16),
          BusyButton(label: 'Save', onPressed: _save),
        ]),
      ),
    );
  }
}

extension on String {
  String ifEmpty(String fallback) => isEmpty ? fallback : this;
}

// ------------------------------------------------------------------ business profile + verification

class BusinessScreen extends ConsumerStatefulWidget {
  const BusinessScreen({super.key});

  @override
  ConsumerState<BusinessScreen> createState() => _BusinessScreenState();
}

class _BusinessScreenState extends ConsumerState<BusinessScreen> {
  final _form = GlobalKey<FormState>();
  final _name = TextEditingController();
  final _desc = TextEditingController();
  final _reg = TextEditingController();
  final _address = TextEditingController();
  final _phone = TextEditingController();
  final _email = TextEditingController();
  Business? _business;
  bool _loading = true;
  String _docType = 'BUSINESS_REGISTRATION';

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    for (final c in [_name, _desc, _reg, _address, _phone, _email]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final b = await ref.read(apiProvider).myBusiness();
      if (b != null) {
        _business = b;
        _name.text = b.name;
        _desc.text = b.description ?? '';
        _reg.text = b.registrationNumber ?? '';
        _address.text = b.address ?? '';
        _phone.text = b.contactPhone ?? '';
        _email.text = b.contactEmail ?? '';
      }
    } catch (e) {
      if (mounted) showError(context, e);
    }
    if (mounted) setState(() => _loading = false);
  }

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    try {
      final b = await ref.read(apiProvider).saveBusiness(_business?.id, {
        'businessName': _name.text.trim(),
        if (_desc.text.trim().isNotEmpty) 'description': _desc.text.trim(),
        if (_reg.text.trim().isNotEmpty) 'registrationNumber': _reg.text.trim(),
        if (_address.text.trim().isNotEmpty) 'address': _address.text.trim(),
        if (_phone.text.trim().isNotEmpty) 'contactPhone': _phone.text.trim(),
        if (_email.text.trim().isNotEmpty) 'contactEmail': _email.text.trim(),
      });
      setState(() => _business = b);
      ref.read(sessionProvider.notifier).reload();
      if (mounted) showInfo(context, 'Business profile saved.');
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _uploadDocument() async {
    final b = _business;
    if (b == null) return;
    final file = await ImagePicker().pickImage(source: ImageSource.gallery, maxWidth: 2400, imageQuality: 90);
    if (file == null) return;
    try {
      await ref.read(apiProvider).submitVerification(b.id, _docType, file);
      await _load();
      if (mounted) showInfo(context, 'Document sent. We will review it shortly.');
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final b = _business;
    return Scaffold(
      appBar: AppBar(title: const Text('Business profile')),
      body: _loading
          ? const LoadingView()
          : Form(
              key: _form,
              child: ListView(padding: const EdgeInsets.all(16), children: [
                if (b != null) Align(alignment: Alignment.centerLeft, child: StatusChip(b.verificationStatus)),
                const SizedBox(height: 12),
                TextFormField(controller: _name, decoration: const InputDecoration(labelText: 'Business name'), validator: (v) => (v == null || v.trim().isEmpty) ? 'Required' : null),
                const SizedBox(height: 12),
                TextFormField(controller: _desc, maxLines: 3, maxLength: 1000, decoration: const InputDecoration(labelText: 'Description', alignLabelWithHint: true)),
                TextFormField(controller: _reg, decoration: const InputDecoration(labelText: 'Registration number (private)')),
                const SizedBox(height: 12),
                TextFormField(controller: _address, decoration: const InputDecoration(labelText: 'Address')),
                const SizedBox(height: 12),
                TextFormField(controller: _phone, keyboardType: TextInputType.phone, decoration: const InputDecoration(labelText: 'Contact phone')),
                const SizedBox(height: 12),
                TextFormField(controller: _email, keyboardType: TextInputType.emailAddress, decoration: const InputDecoration(labelText: 'Contact e-mail')),
                const SizedBox(height: 16),
                BusyButton(label: 'Save', onPressed: _save),
                if (b != null) ...[
                  const Divider(height: 40),
                  Text('Get the verified badge', style: Theme.of(context).textTheme.titleMedium),
                  const SizedBox(height: 4),
                  Text('Upload a clear photo of an identity or business document. Only deMarket administrators can see it, and it is never shown to buyers.', style: Theme.of(context).textTheme.bodySmall),
                  const SizedBox(height: 12),
                  DropdownButtonFormField<String>(
                    initialValue: _docType,
                    decoration: const InputDecoration(labelText: 'Document type'),
                    items: const [
                      DropdownMenuItem(value: 'BUSINESS_REGISTRATION', child: Text('Business registration')),
                      DropdownMenuItem(value: 'NATIONAL_ID', child: Text('National ID')),
                      DropdownMenuItem(value: 'TAX_CLEARANCE', child: Text('Tax clearance')),
                      DropdownMenuItem(value: 'PROOF_OF_ADDRESS', child: Text('Proof of address')),
                    ],
                    onChanged: (v) => setState(() => _docType = v ?? _docType),
                  ),
                  const SizedBox(height: 12),
                  if (b.verificationStatus == 'VERIFIED')
                    const ListTile(leading: Icon(Icons.verified, color: Colors.green), title: Text('Your business is verified'))
                  else if (b.verificationStatus == 'PENDING')
                    const ListTile(leading: Icon(Icons.hourglass_top), title: Text('Under review'))
                  else
                    OutlinedButton.icon(onPressed: _uploadDocument, icon: const Icon(Icons.upload_file), label: const Text('Upload document')),
                ],
              ]),
            ),
    );
  }
}

// ------------------------------------------------------------------ plans

final _plansProvider = FutureProvider.autoDispose<(List<Plan>, List<Subscription>)>((ref) async {
  final api = ref.watch(apiProvider);
  return (await api.plans(), await api.mySubscriptions());
});

class PlansScreen extends ConsumerWidget {
  const PlansScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: AppBar(title: const Text('Plans')),
      body: AsyncView<(List<Plan>, List<Subscription>)>(
        value: ref.watch(_plansProvider),
        onRetry: () => ref.invalidate(_plansProvider),
        builder: (data) {
          final (plans, subs) = data;
          final active = subs.where((s) => s.status == 'ACTIVE').toList();
          return ListView(padding: const EdgeInsets.all(16), children: [
            for (final s in active)
              Card(color: Theme.of(context).colorScheme.primaryContainer, child: ListTile(leading: const Icon(Icons.workspace_premium), title: Text('Current plan: ${s.plan.name}'), subtitle: Text('Renews / ends ${formatDate(s.expiresAt)}'))),
            const SizedBox(height: 8),
            for (final p in plans)
              Card(
                child: Padding(
                  padding: const EdgeInsets.all(16),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Row(children: [Expanded(child: Text(p.name, style: Theme.of(context).textTheme.titleMedium)), Text(p.price == 0 ? 'Free' : '${formatMoney(p.price, p.currency)} / ${p.durationDays} days', style: const TextStyle(fontWeight: FontWeight.w700))]),
                    if (p.description != null) Text(p.description!),
                    const SizedBox(height: 8),
                    Text('Up to ${p.listingLimit} active listings'),
                    Text('Analytics: ${titleCase(p.analyticsLevel)}'),
                    if (p.price > 0) ...[
                      const SizedBox(height: 12),
                      FilledButton(
                        onPressed: active.any((s) => s.plan.id == p.id)
                            ? null
                            : () async {
                                try {
                                  final sub = await ref.read(apiProvider).subscribe(p.id);
                                  if (context.mounted) await context.push('/pay?purpose=SUBSCRIPTION&subjectId=${sub.id}&title=${Uri.encodeComponent(p.name)}');
                                  ref.invalidate(_plansProvider);
                                } catch (e) {
                                  if (context.mounted) showError(context, e);
                                }
                              },
                        child: Text(active.any((s) => s.plan.id == p.id) ? 'Current plan' : 'Choose ${p.name}'),
                      ),
                    ],
                  ]),
                ),
              ),
          ]);
        },
      ),
    );
  }
}

// ------------------------------------------------------------------ analytics

final _analyticsProvider = FutureProvider.autoDispose.family<SellerAnalytics, int>((ref, days) => ref.watch(apiProvider).analytics(days: days));

class AnalyticsScreen extends ConsumerStatefulWidget {
  const AnalyticsScreen({super.key});

  @override
  ConsumerState<AnalyticsScreen> createState() => _AnalyticsScreenState();
}

class _AnalyticsScreenState extends ConsumerState<AnalyticsScreen> {
  int _days = 30;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Sales analytics')),
      body: AsyncView<SellerAnalytics>(
        value: ref.watch(_analyticsProvider(_days)),
        onRetry: () => ref.invalidate(_analyticsProvider(_days)),
        builder: (a) {
          Widget stat(String label, Object? value) => Card(child: Padding(padding: const EdgeInsets.all(12), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [Text('${value ?? '-'}', style: Theme.of(context).textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.w800)), Text(label, style: Theme.of(context).textTheme.bodySmall)])));
          final maxViews = a.viewsByDay.fold<int>(1, (m, e) => e.value > m ? e.value : m);
          return ListView(padding: const EdgeInsets.all(16), children: [
            SegmentedButton<int>(showSelectedIcon: false, segments: const [ButtonSegment(value: 7, label: Text('7 days')), ButtonSegment(value: 30, label: Text('30 days')), ButtonSegment(value: 90, label: Text('90 days'))], selected: {_days}, onSelectionChanged: (s) => setState(() => _days = s.first)),
            const SizedBox(height: 12),
            GridView.count(shrinkWrap: true, physics: const NeverScrollableScrollPhysics(), crossAxisCount: 2, childAspectRatio: 2, mainAxisSpacing: 8, crossAxisSpacing: 8, children: [
              stat('Active listings', a.activeListings),
              stat('Sold', a.soldListings),
              if (a.totalViews != null) stat('Views', a.totalViews),
              if (a.totalFavorites != null) stat('Saves', a.totalFavorites),
              if (a.totalConversations != null) stat('Enquiries', a.totalConversations),
              if (a.completedOrders != null) stat('Completed orders', a.completedOrders),
            ]),
            if (a.level == 'NONE')
              Card(child: ListTile(leading: const Icon(Icons.lock_outline), title: const Text('See views, saves and enquiries'), subtitle: const Text('Upgrade to a plan with analytics.'), trailing: const Icon(Icons.chevron_right), onTap: () => context.push('/plans'))),
            if (a.level == 'ADVANCED') ...[
              const SizedBox(height: 8),
              if (a.revenue != null) Text('Sales value: ${a.revenue!.toStringAsFixed(2)}  -  Enquiry-to-sale: ${a.conversionRate ?? 0}%', style: Theme.of(context).textTheme.titleSmall),
              const SizedBox(height: 16),
              Text('Views per day', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: 8),
              SizedBox(
                height: 120,
                child: a.viewsByDay.isEmpty
                    ? const Center(child: Text('No views in this period'))
                    : Row(crossAxisAlignment: CrossAxisAlignment.end, children: [
                        for (final e in a.viewsByDay)
                          Expanded(child: Tooltip(message: '${formatDate(e.key)}: ${e.value}', child: Container(margin: const EdgeInsets.symmetric(horizontal: 1), height: 8 + 104 * e.value / maxViews, decoration: BoxDecoration(color: Theme.of(context).colorScheme.primary, borderRadius: BorderRadius.circular(3))))),
                      ]),
              ),
              const SizedBox(height: 16),
              Text('Top listings', style: Theme.of(context).textTheme.titleMedium),
              for (final l in a.topListings) ListTile(contentPadding: EdgeInsets.zero, title: Text(l.title, maxLines: 1, overflow: TextOverflow.ellipsis), subtitle: Text('${l.views} views  -  ${l.favorites} saves  -  ${l.conversations} chats')),
            ],
          ]);
        },
      ),
    );
  }
}

// ------------------------------------------------------------------ payment history

class PaymentsScreen extends ConsumerWidget {
  const PaymentsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final api = ref.watch(apiProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Payment history')),
      body: PagedView<Payment>(
        fetch: api.myPayments,
        empty: const EmptyView(icon: Icons.payments_outlined, title: 'No payments yet'),
        itemBuilder: (c, p) => Card(
          child: ListTile(
            onTap: () => context.push('/payments/${p.id}'),
            leading: Icon(p.purpose == 'ORDER' ? Icons.shopping_bag_outlined : p.purpose == 'SUBSCRIPTION' ? Icons.workspace_premium_outlined : Icons.campaign_outlined),
            title: Text(formatMoney(p.amount, p.currency)),
            subtitle: Text('${titleCase(p.purpose)}  -  ${formatDate(p.createdAt)}'),
            trailing: StatusChip(p.status),
          ),
        ),
      ),
    );
  }
}

// ------------------------------------------------------------------ notifications

class NotificationsScreen extends ConsumerStatefulWidget {
  const NotificationsScreen({super.key});

  @override
  ConsumerState<NotificationsScreen> createState() => _NotificationsScreenState();
}

class _NotificationsScreenState extends ConsumerState<NotificationsScreen> {
  final _key = GlobalKey<PagedViewState<AppNotification>>();

  String? _route(AppNotification n) => switch (n.referenceType) {
        'LISTING' => '/listing/${n.referenceId}',
        'ORDER' => '/orders/${n.referenceId}',
        'PAYMENT' => '/payments/${n.referenceId}',
        'DELIVERY' => '/delivery/${n.referenceId}',
        'CONVERSATION' => '/chat/${n.referenceId}',
        'USER' => '/seller/${n.referenceId}',
        'BUSINESS' => '/business',
        'SUBSCRIPTION' => '/plans',
        _ => null,
      };

  IconData _icon(String type) => switch (type) {
        'ORDER' => Icons.receipt_long_outlined,
        'PAYMENT' => Icons.payments_outlined,
        'DELIVERY' => Icons.local_shipping_outlined,
        'NEW_MESSAGE' => Icons.chat_bubble_outline,
        'NEW_REVIEW' => Icons.star_outline,
        'VERIFICATION' => Icons.verified_outlined,
        'ACCOUNT' => Icons.person_outline,
        _ => Icons.notifications_outlined,
      };

  @override
  Widget build(BuildContext context) {
    final api = ref.watch(apiProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Notifications'), actions: [
        TextButton(
          onPressed: () async {
            await api.markAllNotificationsRead();
            ref.invalidate(unreadNotificationsProvider);
            _key.currentState?.refresh();
          },
          child: const Text('Mark all read'),
        ),
      ]),
      body: PagedView<AppNotification>(
        key: _key,
        fetch: api.notifications,
        empty: const EmptyView(icon: Icons.notifications_none, title: 'You\'re all caught up'),
        padding: const EdgeInsets.symmetric(vertical: 4),
        itemBuilder: (c, n) => ListTile(
          tileColor: n.read ? null : Theme.of(context).colorScheme.primaryContainer.withValues(alpha: 0.35),
          leading: CircleAvatar(child: Icon(_icon(n.type))),
          title: Text(n.title, style: TextStyle(fontWeight: n.read ? null : FontWeight.w700)),
          subtitle: Text('${n.message}\n${timeAgo(n.createdAt)}'),
          isThreeLine: true,
          onTap: () async {
            if (!n.read) {
              api.markNotificationRead(n.id).then((_) => ref.invalidate(unreadNotificationsProvider)).ignore();
            }
            final r = _route(n);
            if (r != null && context.mounted) context.push(r);
          },
        ),
      ),
    );
  }
}

// ------------------------------------------------------------------ settings

class SettingsScreen extends ConsumerWidget {
  const SettingsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: AppBar(title: const Text('Settings')),
      body: ListView(children: [
        ListTile(leading: const Icon(Icons.lock_outline), title: const Text('Change password'), trailing: const Icon(Icons.chevron_right), onTap: () => context.push('/change-password')),
        ListTile(leading: const Icon(Icons.block), title: const Text('Blocked users'), trailing: const Icon(Icons.chevron_right), onTap: () => context.push('/blocked')),
        const Divider(),
        ListTile(
          leading: Icon(Icons.delete_forever_outlined, color: Theme.of(context).colorScheme.error),
          title: Text('Deactivate my account', style: TextStyle(color: Theme.of(context).colorScheme.error)),
          subtitle: const Text('Removes your listings and signs you out.'),
          onTap: () async {
            if (!await confirm(context, title: 'Deactivate your account?', message: 'Your listings will be removed and you will be signed out. This cannot be undone from the app.', action: 'Deactivate', destructive: true)) return;
            try {
              await ref.read(apiProvider).deactivate();
              await ref.read(sessionProvider.notifier).expire();
              if (context.mounted) context.go('/welcome');
            } catch (e) {
              if (context.mounted) showError(context, e);
            }
          },
        ),
        const AboutListTile(applicationName: 'deMarket', applicationLegalese: 'Buy and sell close to home.'),
      ]),
    );
  }
}

class ChangePasswordScreen extends ConsumerStatefulWidget {
  const ChangePasswordScreen({super.key});

  @override
  ConsumerState<ChangePasswordScreen> createState() => _ChangePasswordScreenState();
}

class _ChangePasswordScreenState extends ConsumerState<ChangePasswordScreen> {
  final _form = GlobalKey<FormState>();
  final _current = TextEditingController();
  final _next = TextEditingController();

  @override
  void dispose() {
    _current.dispose();
    _next.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    try {
      await ref.read(apiProvider).changePassword(_current.text, _next.text);
      if (!mounted) return;
      showInfo(context, 'Password changed. Please sign in again.');
      await ref.read(sessionProvider.notifier).expire();
      if (mounted) context.go('/login');
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Change password')),
      body: Form(
        key: _form,
        child: ListView(padding: const EdgeInsets.all(16), children: [
          TextFormField(controller: _current, obscureText: true, decoration: const InputDecoration(labelText: 'Current password'), validator: (v) => (v == null || v.isEmpty) ? 'Required' : null),
          const SizedBox(height: 12),
          TextFormField(controller: _next, obscureText: true, decoration: const InputDecoration(labelText: 'New password', helperText: passwordHint), validator: validatePassword),
          const SizedBox(height: 16),
          BusyButton(label: 'Change password', onPressed: _save),
        ]),
      ),
    );
  }
}

class BlockedUsersScreen extends ConsumerStatefulWidget {
  const BlockedUsersScreen({super.key});

  @override
  ConsumerState<BlockedUsersScreen> createState() => _BlockedUsersScreenState();
}

class _BlockedUsersScreenState extends ConsumerState<BlockedUsersScreen> {
  late Future<List<BlockedUser>> _future = ref.read(apiProvider).blocked();

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Blocked users')),
      body: FutureBuilder<List<BlockedUser>>(
        future: _future,
        builder: (c, snap) {
          if (snap.connectionState != ConnectionState.done) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: () => setState(() => _future = ref.read(apiProvider).blocked()));
          final list = snap.data!;
          if (list.isEmpty) return const EmptyView(icon: Icons.block, title: 'You have not blocked anyone');
          return ListView(children: [
            for (final u in list)
              ListTile(
                leading: UserAvatar(url: u.profileImageUrl, name: u.displayName),
                title: Text(u.displayName),
                trailing: TextButton(
                  onPressed: () async {
                    try {
                      await ref.read(apiProvider).unblock(u.userId);
                      setState(() => _future = ref.read(apiProvider).blocked());
                    } catch (e) {
                      if (context.mounted) showError(context, e);
                    }
                  },
                  child: const Text('Unblock'),
                ),
              ),
          ]);
        },
      ),
    );
  }
}
