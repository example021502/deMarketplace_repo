import 'package:intl/intl.dart';

import '../models/models.dart';

/// "US$ 1,250" / "ZWG 3,000.50" - the currency symbol of the listing, never converted.
String formatMoney(double amount, Currency? currency) {
  final decimals = currency?.decimals ?? 2;
  final f = NumberFormat.decimalPatternDigits(decimalDigits: amount == amount.roundToDouble() ? 0 : decimals);
  final symbol = currency?.symbol ?? '';
  final code = currency?.code ?? '';
  final prefix = symbol.isNotEmpty && symbol != code ? symbol : code;
  return prefix.isEmpty ? f.format(amount) : '$prefix ${f.format(amount)}';
}

String formatDate(DateTime? d) => d == null ? '' : DateFormat.yMMMd().format(d);

String formatDateTime(DateTime? d) => d == null ? '' : DateFormat.yMMMd().add_jm().format(d);

/// "5 min ago", "Yesterday", "12 Mar".
String timeAgo(DateTime? d) {
  if (d == null) return '';
  final diff = DateTime.now().difference(d);
  if (diff.inSeconds < 60) return 'Just now';
  if (diff.inMinutes < 60) return '${diff.inMinutes} min ago';
  if (diff.inHours < 24) return '${diff.inHours} h ago';
  if (diff.inDays == 1) return 'Yesterday';
  if (diff.inDays < 7) return '${diff.inDays} days ago';
  return DateFormat.MMMd().format(d);
}

String conditionLabel(String? c) => switch (c) {
      'BRAND_NEW' => 'Brand new',
      'LIKE_NEW' => 'Like new',
      'EXCELLENT' => 'Excellent',
      'GOOD' => 'Good',
      'FAIR' => 'Fair',
      'FOR_PARTS_OR_REPAIR' => 'For parts / repair',
      _ => c ?? '',
    };

const conditions = ['BRAND_NEW', 'LIKE_NEW', 'EXCELLENT', 'GOOD', 'FAIR', 'FOR_PARTS_OR_REPAIR'];

String titleCase(String s) => s.isEmpty ? s : s.split('_').map((w) => w.isEmpty ? w : '${w[0]}${w.substring(1).toLowerCase()}').join(' ');

String deliveryMethodLabel(String m) => switch (m) {
      'COLLECTION' => 'Collect from seller',
      'SELLER_DELIVERY' => 'Seller delivers',
      'PLATFORM_DELIVERY' => 'Courier delivery',
      _ => titleCase(m),
    };

String distanceLabel(double? km) => km == null ? '' : (km < 1 ? '<1 km' : '${km.round()} km');
