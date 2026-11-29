import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/format.dart';
import '../../core/network/api_exception.dart';
import '../../core/providers.dart';
import '../../core/widgets.dart';
import '../../models/models.dart';

// ------------------------------------------------------------------ order list

class OrdersScreen extends ConsumerStatefulWidget {
  const OrdersScreen({super.key});

  @override
  ConsumerState<OrdersScreen> createState() => _OrdersScreenState();
}

class _OrdersScreenState extends ConsumerState<OrdersScreen> {
  String? _role;

  @override
  Widget build(BuildContext context) {
    final api = ref.watch(apiProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Orders')),
      body: Column(children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(12, 8, 12, 0),
          child: SegmentedButton<String?>(
            showSelectedIcon: false,
            segments: const [ButtonSegment(value: null, label: Text('All')), ButtonSegment(value: 'buyer', label: Text('Buying')), ButtonSegment(value: 'seller', label: Text('Selling'))],
            selected: {_role},
            onSelectionChanged: (s) => setState(() => _role = s.first),
          ),
        ),
        Expanded(
          child: PagedView<Order>(
            resetKey: _role,
            fetch: (page) => api.orders(_role, page),
            empty: const EmptyView(icon: Icons.receipt_long_outlined, title: 'No orders yet', message: 'When you buy or sell an item, the order appears here.'),
            itemBuilder: (c, o) => Card(
              child: ListTile(
                onTap: () => context.push('/orders/${o.id}'),
                leading: NetImage(o.listingImageUrl, width: 56, height: 56, radius: 8),
                title: Text(o.listingTitle ?? 'Order', maxLines: 1, overflow: TextOverflow.ellipsis),
                subtitle: Text('${formatMoney(o.price, o.currency)}  -  ${timeAgo(o.createdAt)}'),
                trailing: StatusChip(o.status),
              ),
            ),
          ),
        ),
      ]),
    );
  }
}

// ------------------------------------------------------------------ order detail

final orderProvider = FutureProvider.autoDispose.family<Order, String>((ref, id) => ref.watch(apiProvider).order(id));
final _orderPaymentsProvider = FutureProvider.autoDispose.family<List<Payment>, String>((ref, id) => ref.watch(apiProvider).orderPayments(id));
final _orderDeliveriesProvider = FutureProvider.autoDispose.family<List<Delivery>, String>((ref, id) async {
  try {
    return await ref.watch(apiProvider).orderDeliveries(id);
  } on ApiException {
    return const []; // collection orders have no delivery
  }
});

class OrderDetailScreen extends ConsumerWidget {
  const OrderDetailScreen({super.key, required this.orderId});
  final String orderId;

  void _reload(WidgetRef ref) {
    ref.invalidate(orderProvider(orderId));
    ref.invalidate(_orderPaymentsProvider(orderId));
    ref.invalidate(_orderDeliveriesProvider(orderId));
  }

  Future<void> _run(BuildContext context, WidgetRef ref, Future<void> Function() action) async {
    try {
      await action();
      _reload(ref);
    } catch (e) {
      if (context.mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final me = ref.watch(sessionProvider).value;
    final order = ref.watch(orderProvider(orderId));
    return Scaffold(
      appBar: AppBar(title: const Text('Order'), actions: [IconButton(tooltip: 'Refresh', onPressed: () => _reload(ref), icon: const Icon(Icons.refresh))]),
      body: AsyncView<Order>(
        value: order,
        onRetry: () => _reload(ref),
        builder: (o) {
          final iAmBuyer = o.buyerId == me?.id;
          final payments = ref.watch(_orderPaymentsProvider(orderId)).value ?? const <Payment>[];
          final deliveries = ref.watch(_orderDeliveriesProvider(orderId)).value ?? const <Delivery>[];
          final api = ref.read(apiProvider);
          final t = Theme.of(context);
          final activePayment = payments.where((p) => p.status == 'PENDING' || p.status == 'PROCESSING').firstOrNull;
          final paidPayment = payments.where((p) => p.status == 'SUCCESSFUL').firstOrNull;
          final delivery = deliveries.where((d) => d.status != 'CANCELLED').firstOrNull;
          return RefreshIndicator(
            onRefresh: () async => _reload(ref),
            child: ListView(padding: const EdgeInsets.all(16), children: [
              Card(
                child: ListTile(
                  onTap: () => context.push('/listing/${o.listingId}'),
                  leading: NetImage(o.listingImageUrl, width: 64, height: 64, radius: 8),
                  title: Text(o.listingTitle ?? 'Item'),
                  subtitle: Text(formatMoney(o.price, o.currency), style: TextStyle(fontWeight: FontWeight.w700, color: t.colorScheme.primary)),
                  trailing: const Icon(Icons.chevron_right),
                ),
              ),
              const SizedBox(height: 8),
              _Row('Status', trailing: StatusChip(o.status)),
              _Row(iAmBuyer ? 'Seller' : 'Buyer', value: iAmBuyer ? o.sellerName : o.buyerName),
              _Row('Receive by', value: deliveryMethodLabel(o.deliveryMethod)),
              _Row('Ordered', value: formatDateTime(o.createdAt)),
              if (o.notes != null && o.notes!.isNotEmpty) _Row('Note', value: o.notes),
              const Divider(height: 32),

              // ---- payment
              Text('Payment', style: t.textTheme.titleMedium),
              const SizedBox(height: 8),
              if (paidPayment != null)
                ListTile(contentPadding: EdgeInsets.zero, leading: Icon(Icons.check_circle, color: t.colorScheme.primary), title: Text('Paid - ${formatMoney(paidPayment.amount, paidPayment.currency)}'), subtitle: Text('${paidPayment.providerName ?? ''}  ${formatDateTime(paidPayment.paidAt)}'))
              else if (activePayment != null)
                _PendingPayment(payment: activePayment, iAmBuyer: iAmBuyer, onChanged: () => _reload(ref))
              else if (o.status == 'CONFIRMED' && iAmBuyer)
                FilledButton.icon(onPressed: () async { await context.push('/pay?purpose=ORDER&subjectId=${o.id}&title=${Uri.encodeComponent(o.listingTitle ?? 'Order')}'); _reload(ref); }, icon: const Icon(Icons.payments_outlined), label: const Text('Pay now'))
              else
                Text(o.status == 'PENDING' ? 'The seller needs to accept the order first.' : 'No payment recorded.', style: t.textTheme.bodyMedium?.copyWith(color: t.colorScheme.outline)),
              const SizedBox(height: 4),
              Text('deMarket does not hold your money. You pay the seller directly; both of you record it here.', style: t.textTheme.bodySmall?.copyWith(color: t.colorScheme.outline)),

              // ---- delivery
              if (o.deliveryMethod != 'COLLECTION' && (o.status == 'CONFIRMED' || o.status == 'COMPLETED' || delivery != null)) ...[
                const Divider(height: 32),
                Text('Delivery', style: t.textTheme.titleMedium),
                const SizedBox(height: 8),
                if (delivery == null)
                  iAmBuyer && o.status == 'CONFIRMED'
                      ? OutlinedButton.icon(onPressed: () async { await context.push('/delivery/book/${o.id}'); _reload(ref); }, icon: const Icon(Icons.local_shipping_outlined), label: const Text('Arrange delivery'))
                      : Text('Waiting for the buyer to arrange delivery.', style: t.textTheme.bodyMedium?.copyWith(color: t.colorScheme.outline))
                else
                  Card(
                    child: ListTile(
                      onTap: () => context.push('/delivery/${delivery.id}'),
                      leading: const Icon(Icons.local_shipping_outlined),
                      title: Text(delivery.partnerName ?? 'Delivery'),
                      subtitle: Text(delivery.destinationAddress ?? ''),
                      trailing: StatusChip(delivery.status),
                    ),
                  ),
              ],

              // ---- actions
              const Divider(height: 32),
              if (!iAmBuyer && o.status == 'PENDING') ...[
                BusyButton(label: 'Accept order', icon: Icons.check, onPressed: () => _run(context, ref, () async { await api.setOrderStatus(o.id, 'CONFIRMED'); })),
                const SizedBox(height: 8),
                BusyButton(outlined: true, label: 'Decline', onPressed: () => _run(context, ref, () async { if (await confirm(context, title: 'Decline this order?', message: 'The buyer will be notified.', action: 'Decline', destructive: true)) await api.setOrderStatus(o.id, 'CANCELLED'); })),
              ],
              if (iAmBuyer && o.status == 'PENDING')
                BusyButton(outlined: true, label: 'Cancel order', onPressed: () => _run(context, ref, () async { if (await confirm(context, title: 'Cancel this order?', message: 'This cannot be undone.', action: 'Cancel order', destructive: true)) await api.setOrderStatus(o.id, 'CANCELLED'); })),
              if (o.status == 'CONFIRMED' && o.deliveryMethod == 'COLLECTION' && iAmBuyer)
                BusyButton(label: 'I received the item', icon: Icons.inventory_2_outlined, onPressed: () => _run(context, ref, () async { if (await confirm(context, title: 'Confirm receipt?', message: 'Only confirm after you have the item in your hands.', action: 'Confirm')) await api.setOrderStatus(o.id, 'COMPLETED'); })),
              if (o.status == 'CONFIRMED' && !iAmBuyer && o.deliveryMethod == 'COLLECTION')
                BusyButton(outlined: true, label: 'Cancel order', onPressed: () => _run(context, ref, () async { if (await confirm(context, title: 'Cancel this order?', message: 'The buyer will be notified.', action: 'Cancel order', destructive: true)) await api.setOrderStatus(o.id, 'CANCELLED'); })),
              if (o.status == 'COMPLETED' || o.status == 'CONFIRMED' || o.status == 'DISPUTED') ...[
                const SizedBox(height: 8),
                if (o.status == 'COMPLETED')
                  OutlinedButton.icon(onPressed: () => context.push('/review?userId=${iAmBuyer ? o.sellerId : o.buyerId}&listingId=${o.listingId}'), icon: const Icon(Icons.star_outline), label: Text('Rate the ${iAmBuyer ? 'seller' : 'buyer'}')),
                if (o.status != 'DISPUTED')
                  TextButton.icon(
                    onPressed: () async {
                      final reason = await askText(context, title: 'Report a problem', hint: 'Describe what went wrong', minLength: 5, maxLength: 1000);
                      if (reason == null || !context.mounted) return;
                      await _run(context, ref, () async { await api.disputeOrder(o.id, reason); });
                    },
                    icon: const Icon(Icons.report_problem_outlined),
                    label: const Text('Something is wrong'),
                  ),
              ],
              const SizedBox(height: 24),
            ]),
          );
        },
      ),
    );
  }
}

class _Row extends StatelessWidget {
  const _Row(this.label, {this.value, this.trailing});
  final String label;
  final String? value;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(children: [SizedBox(width: 100, child: Text(label, style: TextStyle(color: Theme.of(context).colorScheme.outline))), Expanded(child: trailing == null ? Text(value ?? '-') : Align(alignment: Alignment.centerLeft, child: trailing))]),
      );
}

class _PendingPayment extends ConsumerWidget {
  const _PendingPayment({required this.payment, required this.iAmBuyer, required this.onChanged});
  final Payment payment;
  final bool iAmBuyer;
  final VoidCallback onChanged;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Card(
      child: ListTile(
        onTap: () async { await context.push('/payments/${payment.id}'); onChanged(); },
        leading: const Icon(Icons.hourglass_top),
        title: Text('${formatMoney(payment.amount, payment.currency)} - ${titleCase(payment.status)}'),
        subtitle: Text(payment.providerName ?? ''),
        trailing: const Icon(Icons.chevron_right),
      ),
    );
  }
}

// ------------------------------------------------------------------ pay (choose provider)

final _providersProvider = FutureProvider.autoDispose<List<PaymentProvider>>((ref) => ref.watch(apiProvider).paymentProviders());

class PayScreen extends ConsumerStatefulWidget {
  const PayScreen({super.key, required this.purpose, required this.subjectId, this.title});
  final String purpose; // ORDER | SUBSCRIPTION | PROMOTION
  final String subjectId;
  final String? title;

  @override
  ConsumerState<PayScreen> createState() => _PayScreenState();
}

class _PayScreenState extends ConsumerState<PayScreen> {
  String? _provider;
  final _phone = TextEditingController();

  @override
  void dispose() {
    _phone.dispose();
    super.dispose();
  }

  Future<void> _pay(List<PaymentProvider> providers) async {
    final p = providers.where((x) => x.code == _provider).firstOrNull;
    if (p == null) {
      showInfo(context, 'Choose how you want to pay.');
      return;
    }
    try {
      final payment = await ref.read(apiProvider).initializePayment(purpose: widget.purpose, subjectId: widget.subjectId, providerCode: p.code, phone: _phone.text.trim());
      if (!mounted) return;
      // Online gateways return a hosted checkout page (always https); the app then polls for the result.
      final url = payment.authorizationUrl;
      context.pushReplacement('/payments/${payment.id}');
      if (url != null) {
        final uri = Uri.tryParse(url);
        if (uri != null && uri.scheme == 'https') await launchUrl(uri, mode: LaunchMode.externalApplication);
      }
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final providers = ref.watch(_providersProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Choose payment method')),
      body: AsyncView<List<PaymentProvider>>(
        value: providers,
        onRetry: () => ref.invalidate(_providersProvider),
        builder: (list) => ListView(padding: const EdgeInsets.all(16), children: [
          if (widget.title != null) Padding(padding: const EdgeInsets.only(bottom: 12), child: Text(widget.title!, style: Theme.of(context).textTheme.titleMedium)),
          RadioGroup<String>(
            groupValue: _provider,
            onChanged: (v) => setState(() => _provider = v),
            child: Column(children: [
              for (final p in list)
                Card(child: RadioListTile<String>(value: p.code, title: Text(p.name), subtitle: Text(p.online ? 'Pay online - secure checkout' : 'Pay the seller directly (cash, EcoCash, bank transfer...) and record it here'))),
            ]),
          ),
          if (list.any((p) => p.code == _provider && p.online)) Padding(padding: const EdgeInsets.only(top: 12), child: TextField(controller: _phone, keyboardType: TextInputType.phone, decoration: const InputDecoration(labelText: 'Mobile money number (if asked)', prefixIcon: Icon(Icons.phone_outlined)))),
          const SizedBox(height: 16),
          BusyButton(label: 'Continue', onPressed: () => _pay(list)),
        ]),
      ),
    );
  }
}

// ------------------------------------------------------------------ payment status

class PaymentScreen extends ConsumerStatefulWidget {
  const PaymentScreen({super.key, required this.paymentId});
  final String paymentId;

  @override
  ConsumerState<PaymentScreen> createState() => _PaymentScreenState();
}

class _PaymentScreenState extends ConsumerState<PaymentScreen> {
  Payment? _payment;
  Object? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final p = await ref.read(apiProvider).payment(widget.paymentId);
      if (mounted) setState(() { _payment = p; _error = null; });
    } catch (e) {
      if (mounted) setState(() => _error = e);
    }
  }

  Future<void> _act(Future<Payment> Function() call) async {
    try {
      final p = await call();
      if (mounted) setState(() => _payment = p);
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final p = _payment;
    final me = ref.watch(sessionProvider).value;
    final api = ref.read(apiProvider);
    final t = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: const Text('Payment'), actions: [IconButton(tooltip: 'Refresh', onPressed: _load, icon: const Icon(Icons.refresh))]),
      body: p == null
          ? (_error != null ? ErrorView(error: _error!, onRetry: _load) : const LoadingView())
          : ListView(padding: const EdgeInsets.all(24), children: [
              Icon(switch (p.status) { 'SUCCESSFUL' => Icons.check_circle, 'FAILED' || 'CANCELLED' => Icons.cancel, 'REFUNDED' || 'PARTIALLY_REFUNDED' => Icons.undo, _ => Icons.hourglass_top }, size: 72, color: switch (p.status) { 'SUCCESSFUL' => t.colorScheme.primary, 'FAILED' || 'CANCELLED' => t.colorScheme.error, _ => t.colorScheme.outline }),
              const SizedBox(height: 12),
              Text(formatMoney(p.amount, p.currency), textAlign: TextAlign.center, style: t.textTheme.headlineMedium?.copyWith(fontWeight: FontWeight.w800)),
              const SizedBox(height: 4),
              Center(child: StatusChip(p.status)),
              const SizedBox(height: 16),
              Text('Reference: ${p.reference}', textAlign: TextAlign.center, style: t.textTheme.bodySmall),
              if (p.failureReason != null) Padding(padding: const EdgeInsets.only(top: 8), child: Text(p.failureReason!, textAlign: TextAlign.center, style: TextStyle(color: t.colorScheme.error))),
              const SizedBox(height: 24),
              if (p.isManual && p.status == 'PENDING' && p.orderId != null) ...[
                Text('Pay the seller directly, then tap the button so they can confirm they received it.', textAlign: TextAlign.center),
                const SizedBox(height: 12),
                BusyButton(label: 'I have paid', icon: Icons.check, onPressed: () => _act(() => api.manualMarkPaid(p.id))),
              ],
              if (p.isManual && p.status == 'PROCESSING' && p.orderId != null)
                FutureBuilder<Order>(
                  future: api.order(p.orderId!),
                  builder: (c, snap) {
                    final iAmSeller = snap.data?.sellerId == me?.id;
                    return iAmSeller
                        ? Column(children: [const Text('The buyer says they paid. Confirm only once the money has reached you.', textAlign: TextAlign.center), const SizedBox(height: 12), BusyButton(label: 'I received the payment', icon: Icons.verified_outlined, onPressed: () => _act(() => api.manualConfirm(p.id)))])
                        : const Text('Waiting for the seller to confirm they received your payment.', textAlign: TextAlign.center);
                  },
                ),
              if (!p.isManual && (p.status == 'PENDING' || p.status == 'PROCESSING')) ...[
                if (p.authorizationUrl != null)
                  OutlinedButton.icon(onPressed: () => launchUrl(Uri.parse(p.authorizationUrl!), mode: LaunchMode.externalApplication), icon: const Icon(Icons.open_in_new), label: const Text('Open payment page')),
                const SizedBox(height: 8),
                const Text('We confirm automatically as soon as the payment provider tells us it went through. Pull to refresh or tap the refresh icon.', textAlign: TextAlign.center),
              ],
              if (p.status == 'PENDING') TextButton(onPressed: () => _act(() => api.cancelPayment(p.id)), child: const Text('Cancel payment')),
              if (p.orderId != null) ...[const SizedBox(height: 8), OutlinedButton(onPressed: () => context.go('/orders/${p.orderId}'), child: const Text('Back to order'))],
            ]),
    );
  }
}

// ------------------------------------------------------------------ delivery: book

class DeliveryBookScreen extends ConsumerStatefulWidget {
  const DeliveryBookScreen({super.key, required this.orderId});
  final String orderId;

  @override
  ConsumerState<DeliveryBookScreen> createState() => _DeliveryBookScreenState();
}

class _DeliveryBookScreenState extends ConsumerState<DeliveryBookScreen> {
  final _address = TextEditingController();
  int? _partner;
  late final Future<List<DeliveryQuote>> _quotes = ref.read(apiProvider).deliveryQuotes(widget.orderId);

  @override
  void dispose() {
    _address.dispose();
    super.dispose();
  }

  Future<void> _book() async {
    if (_partner == null) {
      showInfo(context, 'Choose a delivery option.');
      return;
    }
    if (_address.text.trim().isEmpty) {
      showInfo(context, 'Enter the delivery address.');
      return;
    }
    try {
      final d = await ref.read(apiProvider).bookDelivery(widget.orderId, _partner!, _address.text.trim());
      if (mounted) context.pushReplacement('/delivery/${d.id}');
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Arrange delivery')),
      body: FutureBuilder<List<DeliveryQuote>>(
        future: _quotes,
        builder: (c, snap) {
          if (snap.connectionState != ConnectionState.done) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!);
          final quotes = snap.data!;
          if (quotes.isEmpty) return const EmptyView(icon: Icons.local_shipping_outlined, title: 'No delivery options available', message: 'Ask the seller to arrange delivery in the chat.');
          return ListView(padding: const EdgeInsets.all(16), children: [
            TextField(controller: _address, maxLines: 2, maxLength: 300, decoration: const InputDecoration(labelText: 'Delivery address', prefixIcon: Icon(Icons.home_outlined))),
            const SizedBox(height: 8),
            RadioGroup<int>(
              groupValue: _partner,
              onChanged: (v) => setState(() => _partner = v),
              child: Column(children: [
                for (final q in quotes)
                  Card(child: RadioListTile<int>(value: q.partnerId, title: Text(q.partnerName), subtitle: Text(q.negotiated ? 'Fee agreed with the seller' : '${formatMoney(q.fee, q.currency)}  -  about ${q.estimatedDays} day${q.estimatedDays == 1 ? '' : 's'}'))),
              ]),
            ),
            const SizedBox(height: 12),
            BusyButton(label: 'Request delivery', onPressed: _book),
          ]);
        },
      ),
    );
  }
}

// ------------------------------------------------------------------ delivery: tracking

/// With a courier the seller only confirms the hand-over; the courier reports the transport steps.
bool iAmSellerCanStep(Delivery d, bool iAmSeller) {
  if (!iAmSeller) return false;
  return d.sellerArranged || d.status == 'QUOTED' || d.status == 'CONFIRMED';
}

class DeliveryScreen extends ConsumerStatefulWidget {
  const DeliveryScreen({super.key, required this.deliveryId});
  final String deliveryId;

  @override
  ConsumerState<DeliveryScreen> createState() => _DeliveryScreenState();
}

class _DeliveryScreenState extends ConsumerState<DeliveryScreen> {
  Delivery? _delivery;
  Order? _order;
  List<TrackingEvent> _events = const [];
  Object? _error;

  static const _sellerSteps = ['CONFIRMED', 'AWAITING_COLLECTION', 'COLLECTED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY'];

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final api = ref.read(apiProvider);
    try {
      final delivery = await api.delivery(widget.deliveryId);
      final events = await api.tracking(widget.deliveryId);
      final order = _order ?? await api.order(delivery.orderId);
      if (mounted) setState(() { _delivery = delivery; _events = events; _order = order; _error = null; });
    } catch (e) {
      if (mounted) setState(() => _error = e);
    }
  }

  Future<void> _act(Future<Delivery> Function() call) async {
    try {
      final d = await call();
      if (!mounted) return;
      setState(() => _delivery = d);
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  /// The next step the seller can record, given the current status.
  String? _nextSellerStep(String status) {
    final i = _sellerSteps.indexOf(status);
    if (status == 'QUOTED') return 'CONFIRMED';
    if (i >= 0 && i < _sellerSteps.length - 1) return _sellerSteps[i + 1];
    return null;
  }

  @override
  Widget build(BuildContext context) {
    final d = _delivery;
    final me = ref.watch(sessionProvider).value;
    final api = ref.read(apiProvider);
    final t = Theme.of(context);
    final iAmBuyer = _order?.buyerId == me?.id;
    final iAmSeller = _order?.sellerId == me?.id;
    final next = (d == null || !iAmSellerCanStep(d, iAmSeller)) ? null : _nextSellerStep(d.status);
    return Scaffold(
      appBar: AppBar(title: const Text('Delivery'), actions: [IconButton(tooltip: 'Refresh', onPressed: _load, icon: const Icon(Icons.refresh))]),
      body: d == null
          ? (_error != null ? ErrorView(error: _error!, onRetry: _load) : const LoadingView())
          : RefreshIndicator(
              onRefresh: _load,
              child: ListView(padding: const EdgeInsets.all(16), children: [
                Row(children: [Expanded(child: Text(d.partnerName ?? 'Delivery', style: t.textTheme.titleLarge)), StatusChip(d.status)]),
                const SizedBox(height: 8),
                if (d.trackingReference != null) Text('Tracking reference: ${d.trackingReference}'),
                const SizedBox(height: 4),
                Text('From: ${d.collectionAddress ?? '-'}'),
                Text('To: ${d.destinationAddress ?? '-'}'),
                if (d.fee > 0) Text('Delivery fee: ${formatMoney(d.fee, d.currency)}'),
                const Divider(height: 32),
                Text('Progress', style: t.textTheme.titleMedium),
                const SizedBox(height: 8),
                if (_events.isEmpty) const Text('No updates yet.'),
                for (var i = 0; i < _events.length; i++)
                  ListTile(
                    dense: true,
                    contentPadding: EdgeInsets.zero,
                    leading: Icon(i == _events.length - 1 ? Icons.radio_button_checked : Icons.check_circle, color: t.colorScheme.primary),
                    title: Text(titleCase(_events[i].status)),
                    subtitle: Text([formatDateTime(_events[i].timestamp), if (_events[i].location != null) _events[i].location].join('  -  ')),
                  ),
                const SizedBox(height: 16),
                if (iAmSeller && next != null) BusyButton(label: 'Mark as ${titleCase(next).toLowerCase()}', onPressed: () => _act(() => api.setDeliveryStatus(d.id, next))),
                if (iAmBuyer && d.sellerArranged && (d.status == 'IN_TRANSIT' || d.status == 'OUT_FOR_DELIVERY'))
                  BusyButton(label: 'I received the item', icon: Icons.inventory_2_outlined, onPressed: () => _act(() => api.confirmDelivery(d.id))),
                if (iAmBuyer && !d.sellerArranged && d.status != 'DELIVERED' && d.status != 'CANCELLED')
                  Padding(padding: const EdgeInsets.only(top: 8), child: Text('The courier confirms delivery - you do not need to do anything.', style: t.textTheme.bodySmall)),
                if (const ['REQUESTED', 'QUOTED', 'CONFIRMED', 'AWAITING_COLLECTION'].contains(d.status)) ...[
                  const SizedBox(height: 8),
                  OutlinedButton(onPressed: () async { final r = await askText(context, title: 'Cancel delivery', hint: 'Why?', action: 'Cancel delivery', minLength: 3); if (r != null) _act(() => api.cancelDelivery(d.id, r)); }, child: const Text('Cancel delivery')),
                ],
                if (const ['DELIVERED', 'FAILED'].contains(d.status))
                  TextButton.icon(onPressed: () async { final r = await askText(context, title: 'Report a problem', hint: 'What went wrong?', minLength: 5); if (r != null) _act(() => api.disputeDelivery(d.id, r)); }, icon: const Icon(Icons.report_problem_outlined), label: const Text('Report a problem')),
              ]),
            ),
    );
  }
}

// ------------------------------------------------------------------ review

class ReviewScreen extends ConsumerStatefulWidget {
  const ReviewScreen({super.key, required this.userId, this.listingId});
  final String userId;
  final String? listingId;

  @override
  ConsumerState<ReviewScreen> createState() => _ReviewScreenState();
}

class _ReviewScreenState extends ConsumerState<ReviewScreen> {
  int _rating = 0;
  final _comment = TextEditingController();
  late final Future<Eligibility> _eligibility = ref.read(apiProvider).reviewEligibility(widget.userId, widget.listingId);

  @override
  void dispose() {
    _comment.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (_rating == 0) {
      showInfo(context, 'Tap a star to rate.');
      return;
    }
    try {
      await ref.read(apiProvider).createReview(revieweeId: widget.userId, listingId: widget.listingId, rating: _rating, comment: _comment.text.trim());
      if (!mounted) return;
      showInfo(context, 'Thank you for your review!');
      context.pop();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Leave a review')),
      body: FutureBuilder<Eligibility>(
        future: _eligibility,
        builder: (c, snap) {
          if (snap.connectionState != ConnectionState.done) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!);
          final e = snap.data!;
          if (!e.eligible) {
            return EmptyView(icon: e.alreadyReviewed ? Icons.check_circle_outline : Icons.lock_outline, title: e.alreadyReviewed ? 'You already reviewed this person' : 'You cannot review yet', message: e.reason);
          }
          return ListView(padding: const EdgeInsets.all(24), children: [
            Text('How was your experience?', textAlign: TextAlign.center, style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: 16),
            Row(mainAxisAlignment: MainAxisAlignment.center, children: [
              for (var i = 1; i <= 5; i++)
                IconButton(
                  tooltip: '$i star${i == 1 ? '' : 's'}',
                  iconSize: 40,
                  onPressed: () => setState(() => _rating = i),
                  icon: Icon(i <= _rating ? Icons.star_rounded : Icons.star_border_rounded, color: const Color(0xFFE6A700)),
                ),
            ]),
            const SizedBox(height: 16),
            TextField(controller: _comment, maxLines: 4, maxLength: 1000, decoration: const InputDecoration(labelText: 'Comment (optional)', alignLabelWithHint: true)),
            const SizedBox(height: 12),
            BusyButton(label: 'Submit review', onPressed: _submit),
          ]);
        },
      ),
    );
  }
}
