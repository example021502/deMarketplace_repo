import 'package:demarket/app/shell.dart';
import 'package:demarket/core/config.dart';
import 'package:demarket/core/format.dart';
import 'package:demarket/features/auth/auth_screens.dart';
import 'package:demarket/models/models.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('AppConfig', () {
    test('default API base URL is https', () {
      expect(Uri.parse(AppConfig.apiBaseUrl).scheme, 'https');
      expect(AppConfig.apiBaseUrl.endsWith('/'), isFalse);
    });
  });

  group('password validation', () {
    test('rejects short, empty and letter-only passwords', () {
      expect(validatePassword('abc1'), isNotNull);
      expect(validatePassword(''), isNotNull);
      expect(validatePassword(null), isNotNull);
      expect(validatePassword('onlyletters'), isNotNull);
      expect(validatePassword('12345678'), isNotNull);
    });
    test('accepts letters plus digits of sufficient length', () {
      expect(validatePassword('Str0ngPassw0rd'), isNull);
    });
  });

  group('formatting', () {
    final usd = Currency(id: 1, code: 'USD', symbol: r'US$');
    test('whole amounts have no decimals', () => expect(formatMoney(1250, usd), r'US$ 1,250'));
    test('fractional amounts keep currency decimals', () => expect(formatMoney(12.5, usd), r'US$ 12.50'));
    test('missing currency falls back to bare number', () => expect(formatMoney(5, null), '5'));
    test('title case of enum names', () => expect(titleCase('IN_PROGRESS'), 'In Progress'));
  });

  group('widgets', () {
    testWidgets('splash screen shows a progress indicator', (tester) async {
      await tester.pumpWidget(const MaterialApp(home: SplashScreen()));
      expect(find.byType(CircularProgressIndicator), findsOneWidget);
    });
  });
}
