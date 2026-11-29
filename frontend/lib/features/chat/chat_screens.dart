import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';

import '../../core/format.dart';
import '../../core/network/api_exception.dart';
import '../../core/providers.dart';
import '../../core/widgets.dart';
import '../../models/models.dart';

// ------------------------------------------------------------------ conversation list

class ConversationsScreen extends ConsumerWidget {
  const ConversationsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final api = ref.watch(apiProvider);
    final me = ref.watch(sessionProvider).value;
    return Scaffold(
      appBar: AppBar(title: const Text('Messages')),
      body: me == null
          ? EmptyView(
              icon: Icons.chat_bubble_outline,
              title: 'Sign in to chat',
              message: 'Message sellers and buyers securely inside deMarket.',
              action: FilledButton(style: FilledButton.styleFrom(minimumSize: const Size(160, 44)), onPressed: () => context.push('/login'), child: const Text('Sign in')),
            )
          : PagedView<Conversation>(
              resetKey: me.id,
              fetch: api.conversations,
              empty: const EmptyView(icon: Icons.chat_bubble_outline, title: 'No conversations yet', message: 'Open a listing and tap Chat to start.'),
              padding: const EdgeInsets.symmetric(vertical: 4),
              itemBuilder: (c, conv) => ListTile(
                onTap: () async {
                  await context.push('/chat/${conv.id}');
                  ref.invalidate(unreadMessagesProvider);
                },
                leading: UserAvatar(url: conv.other.profileImageUrl, name: conv.other.displayName, radius: 24),
                title: Row(children: [Flexible(child: Text(conv.other.displayName, overflow: TextOverflow.ellipsis, style: TextStyle(fontWeight: conv.unreadCount > 0 ? FontWeight.w700 : null))), if (conv.other.verified) const Padding(padding: EdgeInsets.only(left: 4), child: VerifiedBadge(size: 14))]),
                subtitle: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  if (conv.listing != null) Text(conv.listing!.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: Theme.of(context).textTheme.labelSmall?.copyWith(color: Theme.of(context).colorScheme.primary)),
                  Text(conv.lastMessage ?? '', maxLines: 1, overflow: TextOverflow.ellipsis),
                ]),
                isThreeLine: conv.listing != null,
                trailing: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.end, children: [
                  Text(timeAgo(conv.lastMessageAt), style: Theme.of(context).textTheme.bodySmall),
                  if (conv.unreadCount > 0) Badge(label: Text('${conv.unreadCount}')),
                ]),
              ),
            ),
    );
  }
}

// ------------------------------------------------------------------ chat

class ChatScreen extends ConsumerStatefulWidget {
  const ChatScreen({super.key, required this.conversationId});
  final String conversationId;

  @override
  ConsumerState<ChatScreen> createState() => _ChatScreenState();
}

class _ChatScreenState extends ConsumerState<ChatScreen> {
  final _input = TextEditingController();
  final _scroll = ScrollController();
  final _messages = <Message>[]; // newest first (the list is rendered reversed)
  Conversation? _conversation;
  Timer? _poll;
  int _nextPage = 1;
  bool _hasMore = false;
  bool _loadingMore = false;
  bool _sending = false;
  Object? _error;
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _open();
    _scroll.addListener(() {
      if (_scroll.position.pixels > _scroll.position.maxScrollExtent - 200) _loadOlder();
    });
  }

  @override
  void dispose() {
    _poll?.cancel();
    _input.dispose();
    _scroll.dispose();
    super.dispose();
  }

  Future<void> _open() async {
    final api = ref.read(apiProvider);
    try {
      final conv = await api.conversation(widget.conversationId);
      final page = await api.messages(widget.conversationId, 0);
      if (!mounted) return;
      setState(() {
        _conversation = conv;
        _messages
          ..clear()
          ..addAll(page.items);
        _hasMore = page.hasNext;
        _loading = false;
      });
      // New messages arrive through a lightweight poll while the chat is open (the server also pushes over /ws).
      _poll = Timer.periodic(const Duration(seconds: 5), (_) => _refresh());
    } catch (e) {
      if (mounted) setState(() { _error = e; _loading = false; });
    }
  }

  Future<void> _refresh() async {
    try {
      final page = await ref.read(apiProvider).messages(widget.conversationId, 0);
      if (!mounted) return;
      final known = _messages.map((m) => m.id).toSet();
      final fresh = page.items.where((m) => !known.contains(m.id)).toList();
      if (fresh.isNotEmpty) setState(() => _messages.insertAll(0, fresh));
    } catch (_) {
      // transient network errors are ignored - the next tick retries
    }
  }

  Future<void> _loadOlder() async {
    if (_loadingMore || !_hasMore) return;
    _loadingMore = true;
    try {
      final page = await ref.read(apiProvider).messages(widget.conversationId, _nextPage);
      if (!mounted) return;
      final known = _messages.map((m) => m.id).toSet();
      setState(() {
        _messages.addAll(page.items.where((m) => !known.contains(m.id)));
        _hasMore = page.hasNext;
        _nextPage++;
      });
    } catch (_) {} finally {
      _loadingMore = false;
    }
  }

  Future<void> _send({String type = 'TEXT', String? content, String? attachmentUrl, double? offer}) async {
    if (_sending) return;
    setState(() => _sending = true);
    try {
      final msg = await ref.read(apiProvider).sendMessage(widget.conversationId, type: type, content: content, attachmentUrl: attachmentUrl, offer: offer);
      if (!mounted) return;
      setState(() {
        _messages.insert(0, msg);
        if (type == 'TEXT') _input.clear();
      });
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  Future<void> _sendImage() async {
    final file = await ImagePicker().pickImage(source: ImageSource.gallery, maxWidth: 1600, imageQuality: 85);
    if (file == null) return;
    try {
      final url = await ref.read(apiProvider).uploadImage(file, folder: 'CHAT');
      await _send(type: 'IMAGE', attachmentUrl: url);
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _makeOffer() async {
    final text = await askText(context, title: 'Make an offer', hint: 'Amount, e.g. 120', action: 'Send offer');
    final value = double.tryParse(text ?? '');
    if (value == null || value <= 0) return;
    await _send(type: 'OFFER', content: 'Offer', offer: value);
  }

  @override
  Widget build(BuildContext context) {
    final me = ref.watch(sessionProvider).value;
    final conv = _conversation;
    return Scaffold(
      appBar: AppBar(
        titleSpacing: 0,
        title: conv == null
            ? const Text('Chat')
            : InkWell(
                onTap: () => context.push('/seller/${conv.other.id}'),
                child: Row(children: [
                  UserAvatar(url: conv.other.profileImageUrl, name: conv.other.displayName, radius: 18),
                  const SizedBox(width: 10),
                  Flexible(child: Text(conv.other.displayName, overflow: TextOverflow.ellipsis)),
                  if (conv.other.verified) const Padding(padding: EdgeInsets.only(left: 4), child: VerifiedBadge()),
                ]),
              ),
        actions: [
          if (conv != null)
            PopupMenuButton<String>(
              tooltip: 'More',
              onSelected: (v) async {
                if (v == 'report') {
                  context.push('/report?type=CONVERSATION&conversationId=${conv.id}&userId=${conv.other.id}');
                } else if (v == 'block') {
                  final ok = await confirm(context, title: 'Block ${conv.other.displayName}?', message: 'You will no longer receive messages from this person.', action: 'Block', destructive: true);
                  if (!ok || !context.mounted) return;
                  try {
                    await ref.read(apiProvider).block(conv.other.id);
                    if (context.mounted) context.pop();
                  } catch (e) {
                    if (context.mounted) showError(context, e);
                  }
                }
              },
              itemBuilder: (c) => const [PopupMenuItem(value: 'report', child: Text('Report conversation')), PopupMenuItem(value: 'block', child: Text('Block user'))],
            ),
        ],
      ),
      body: _loading
          ? const LoadingView()
          : _error != null
              ? ErrorView(error: _error!, onRetry: () { setState(() { _loading = true; _error = null; }); _open(); })
              : Column(children: [
                  if (conv?.listing != null) _ListingStrip(listing: conv!.listing!),
                  Expanded(
                    child: _messages.isEmpty
                        ? const EmptyView(icon: Icons.chat_outlined, title: 'Say hello', message: 'Be polite and keep payments inside the order flow.')
                        : ListView.builder(
                            controller: _scroll,
                            reverse: true,
                            padding: const EdgeInsets.all(12),
                            itemCount: _messages.length,
                            itemBuilder: (c, i) => _Bubble(message: _messages[i], mine: _messages[i].senderId == me?.id, listing: conv?.listing),
                          ),
                  ),
                  SafeArea(
                    top: false,
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(8, 4, 8, 8),
                      child: Row(children: [
                        IconButton(tooltip: 'Send a photo', onPressed: _sendImage, icon: const Icon(Icons.image_outlined)),
                        if (conv?.listing?.negotiable == true && conv?.listing?.sellerId != me?.id) IconButton(tooltip: 'Make an offer', onPressed: _makeOffer, icon: const Icon(Icons.local_offer_outlined)),
                        Expanded(
                          child: TextField(
                            controller: _input,
                            minLines: 1,
                            maxLines: 4,
                            maxLength: 2000,
                            textCapitalization: TextCapitalization.sentences,
                            decoration: const InputDecoration(hintText: 'Message', counterText: '', isDense: true),
                          ),
                        ),
                        const SizedBox(width: 4),
                        IconButton.filled(
                          tooltip: 'Send',
                          onPressed: _sending ? null : () { final t = _input.text.trim(); if (t.isNotEmpty) _send(content: t); },
                          icon: const Icon(Icons.send),
                        ),
                      ]),
                    ),
                  ),
                ]),
    );
  }
}

class _ListingStrip extends StatelessWidget {
  const _ListingStrip({required this.listing});
  final ListingSummary listing;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: Theme.of(context).colorScheme.surfaceContainerHighest,
      child: InkWell(
        onTap: () => context.push('/listing/${listing.id}'),
        child: Padding(
          padding: const EdgeInsets.all(8),
          child: Row(children: [
            NetImage(listing.thumbnailUrl, width: 44, height: 44, radius: 8),
            const SizedBox(width: 10),
            Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [Text(listing.title, maxLines: 1, overflow: TextOverflow.ellipsis), Text(formatMoney(listing.price, listing.currency), style: const TextStyle(fontWeight: FontWeight.w700))])),
            const Icon(Icons.chevron_right),
          ]),
        ),
      ),
    );
  }
}

class _Bubble extends StatelessWidget {
  const _Bubble({required this.message, required this.mine, this.listing});
  final Message message;
  final bool mine;
  final ListingSummary? listing;

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context);
    final bg = mine ? t.colorScheme.primary : t.colorScheme.surfaceContainerHighest;
    final fg = mine ? t.colorScheme.onPrimary : t.colorScheme.onSurface;
    Widget content;
    if (message.type == 'IMAGE' && message.attachmentUrl != null) {
      content = NetImage(message.attachmentUrl, width: 220, height: 220, radius: 10, semanticLabel: 'Photo sent in chat');
    } else if (message.type == 'OFFER') {
      content = Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
        Text('Offer', style: TextStyle(color: fg.withValues(alpha: 0.8), fontSize: 12)),
        Text(formatMoney(message.offerAmount ?? 0, listing?.currency), style: TextStyle(color: fg, fontSize: 20, fontWeight: FontWeight.w800)),
      ]);
    } else {
      content = SelectableText(message.content ?? '', style: TextStyle(color: fg));
    }
    return Align(
      alignment: mine ? Alignment.centerRight : Alignment.centerLeft,
      child: Container(
        margin: const EdgeInsets.symmetric(vertical: 3),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
        constraints: BoxConstraints(maxWidth: MediaQuery.of(context).size.width * 0.78),
        decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.only(topLeft: const Radius.circular(16), topRight: const Radius.circular(16), bottomLeft: Radius.circular(mine ? 16 : 4), bottomRight: Radius.circular(mine ? 4 : 16))),
        child: Column(crossAxisAlignment: CrossAxisAlignment.end, mainAxisSize: MainAxisSize.min, children: [
          Align(alignment: Alignment.centerLeft, child: content),
          const SizedBox(height: 2),
          Text(formatTimeShort(message.createdAt), style: TextStyle(color: fg.withValues(alpha: 0.7), fontSize: 10)),
        ]),
      ),
    );
  }
}

String formatTimeShort(DateTime? d) {
  if (d == null) return '';
  final h = d.hour.toString().padLeft(2, '0');
  final m = d.minute.toString().padLeft(2, '0');
  return '$h:$m';
}

// ------------------------------------------------------------------ report (listing / user / conversation)

class ReportScreen extends ConsumerStatefulWidget {
  const ReportScreen({super.key, required this.type, this.listingId, this.userId, this.conversationId});
  final String type;
  final String? listingId;
  final String? userId;
  final String? conversationId;

  @override
  ConsumerState<ReportScreen> createState() => _ReportScreenState();
}

class _ReportScreenState extends ConsumerState<ReportScreen> {
  static const _reasons = {
    'SPAM': 'Spam or misleading',
    'FRAUD': 'Scam or fraud',
    'PROHIBITED': 'Prohibited item',
    'COUNTERFEIT': 'Counterfeit or fake',
    'ABUSE': 'Abusive behaviour',
    'DUPLICATE': 'Duplicate listing',
    'OTHER': 'Something else',
  };
  String _reason = 'FRAUD';
  final _details = TextEditingController();
  ApiException? _error;

  @override
  void dispose() {
    _details.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    try {
      await ref.read(apiProvider).report(
            type: widget.type,
            listingId: widget.listingId,
            userId: widget.userId,
            conversationId: widget.conversationId,
            reason: _reason,
            description: _details.text.trim(),
          );
      if (!mounted) return;
      showInfo(context, 'Thank you - our team will review your report.');
      context.pop();
    } catch (e) {
      if (mounted) setState(() => _error = ApiException.from(e));
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Report')),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        Text('What is wrong?', style: Theme.of(context).textTheme.titleMedium),
        RadioGroup<String>(
          groupValue: _reason,
          onChanged: (v) => setState(() => _reason = v ?? _reason),
          child: Column(children: [for (final e in _reasons.entries) RadioListTile<String>(contentPadding: EdgeInsets.zero, value: e.key, title: Text(e.value))]),
        ),
        TextField(controller: _details, maxLines: 4, maxLength: 1000, decoration: const InputDecoration(labelText: 'Details (optional)', alignLabelWithHint: true)),
        if (_error != null) Padding(padding: const EdgeInsets.only(bottom: 8), child: Text(_error!.message, style: TextStyle(color: Theme.of(context).colorScheme.error))),
        const SizedBox(height: 8),
        BusyButton(label: 'Submit report', onPressed: _submit),
      ]),
    );
  }
}
