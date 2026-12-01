import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:voiceflow_ai/core/config/app_config.dart';
import 'package:voiceflow_ai/core/theme/keyboard_themes.dart';
import 'package:voiceflow_ai/presentation/screens/keyboard_theme_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('KeyboardThemes provides 10 presets including light, dark, and 8 color themes', () {
    expect(KeyboardThemes.presets.length, 10);
    final ids = KeyboardThemes.presets.map((p) => p.id).toSet();
    expect(ids.contains('default_light'), isTrue);
    expect(ids.contains('default_dark'), isTrue);
    expect(ids.contains('ayyzan_pink'), isTrue);
    expect(ids.contains('ocean_blue'), isTrue);
    expect(ids.contains('emerald_green'), isTrue);
    expect(ids.contains('teal_breeze'), isTrue);
    expect(ids.contains('royal_purple'), isTrue);
    expect(ids.contains('sunset_orange'), isTrue);
    expect(ids.contains('amoled_black'), isTrue);
    expect(ids.contains('slate_grey'), isTrue);

    expect(KeyboardThemes.getById('default_light').isLight, isTrue);
    expect(KeyboardThemes.getById('default_dark').isLight, isFalse);
    expect(KeyboardThemes.getById('unknown').id, 'default_dark');
  });

  test('AppConfig persists keyboard theme and key borders in SharedPreferences', () async {
    SharedPreferences.setMockInitialValues({});
    await AppConfig.loadConfig();

    expect(AppConfig.kbThemeId, 'default_dark');
    expect(AppConfig.kbKeyBorders, isTrue);

    await AppConfig.saveKbTheme(
      themeId: 'ayyzan_pink',
      keyBorders: false,
    );

    final prefs = await SharedPreferences.getInstance();
    expect(prefs.getString(AppConfig.keyKbThemeId), 'ayyzan_pink');
    expect(prefs.getBool(AppConfig.keyKbKeyBorders), isFalse);

    await AppConfig.loadConfig();
    expect(AppConfig.kbThemeId, 'ayyzan_pink');
    expect(AppConfig.kbKeyBorders, isFalse);
  });

  testWidgets('KeyboardThemeScreen bottom sheet preview Cancel does not save, Apply saves', (tester) async {
    SharedPreferences.setMockInitialValues({});
    await AppConfig.loadConfig();

    await tester.pumpWidget(
      const MaterialApp(home: KeyboardThemeScreen()),
    );
    await tester.pumpAndSettle();

    // Tap Default Light preset
    final lightTile = find.text('ডিফল্ট লাইট');
    await tester.ensureVisible(lightTile.first);
    await tester.tap(lightTile.first);
    await tester.pumpAndSettle();

    // Preview sheet appears with Cancel and Apply
    expect(find.text('বাতিল (Cancel)'), findsOneWidget);
    expect(find.text('প্রয়োগ করুন (Apply)'), findsOneWidget);

    // Tap Cancel -> theme stays default_dark
    await tester.tap(find.text('বাতিল (Cancel)'));
    await tester.pumpAndSettle();
    expect(AppConfig.kbThemeId, 'default_dark');

    // Open again and tap Apply -> theme updates to default_light
    await tester.tap(lightTile.first);
    await tester.pumpAndSettle();
    await tester.tap(find.text('প্রয়োগ করুন (Apply)'));
    await tester.pumpAndSettle();
    expect(AppConfig.kbThemeId, 'default_light');
  });
}
