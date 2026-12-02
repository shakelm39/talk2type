import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:voiceflow_ai/core/config/app_config.dart';
import 'package:voiceflow_ai/core/theme/keyboard_themes.dart';
import 'package:voiceflow_ai/presentation/screens/keyboard_theme_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('KeyboardThemes provides 10 standard and 6 neon presets (16 total)', () {
    expect(KeyboardThemes.presets.length, 16);
    expect(KeyboardThemes.standardPresets.length, 10);
    expect(KeyboardThemes.neonPresets.length, 6);

    final ids = KeyboardThemes.presets.map((p) => p.id).toSet();
    for (final id in [
      'default_light',
      'default_dark',
      'ayyzan_pink',
      'ocean_blue',
      'emerald_green',
      'teal_breeze',
      'royal_purple',
      'sunset_orange',
      'amoled_black',
      'slate_grey',
      'neon_outline',
      'neon_pink_blue',
      'glossy_jelly',
      'rgb_glow',
      'rgb_glow_photo',
      'cyber_blue',
    ]) {
      expect(ids.contains(id), isTrue, reason: 'Missing $id');
    }

    expect(KeyboardThemes.getById('default_light').isLight, isTrue);
    expect(KeyboardThemes.getById('default_dark').isLight, isFalse);
    expect(KeyboardThemes.getById('neon_outline').isNeon, isTrue);
    expect(KeyboardThemes.getById('neon_outline').isRainbow, isTrue);
    expect(KeyboardThemes.getById('neon_pink_blue').isRainbow, isFalse);
    expect(KeyboardThemes.getById('cyber_blue').isNeon, isTrue);
    expect(KeyboardThemes.getById('unknown').id, 'default_dark');
  });

  test('AppConfig persists keyboard theme, key borders and neon options in SharedPreferences', () async {
    SharedPreferences.setMockInitialValues({});
    await AppConfig.loadConfig();

    expect(AppConfig.kbThemeId, 'default_dark');
    expect(AppConfig.kbKeyBorders, isTrue);
    expect(AppConfig.kbNeonLed, isFalse);
    expect(AppConfig.kbNeonTapGlow, isTrue);
    expect(AppConfig.kbNeonSparkle, isFalse);
    expect(AppConfig.kbNeonGlow, closeTo(0.75, 0.001));

    await AppConfig.saveKbTheme(
      themeId: 'neon_outline',
      keyBorders: true,
      neonLed: true,
      neonTapGlow: false,
      neonSparkle: true,
      neonGlow: 0.9,
    );

    final prefs = await SharedPreferences.getInstance();
    expect(prefs.getString(AppConfig.keyKbThemeId), 'neon_outline');
    expect(prefs.getBool(AppConfig.keyKbKeyBorders), isTrue);
    expect(prefs.getBool(AppConfig.keyKbNeonLed), isTrue);
    expect(prefs.getBool(AppConfig.keyKbNeonTapGlow), isFalse);
    expect(prefs.getBool(AppConfig.keyKbNeonSparkle), isTrue);
    expect(prefs.getDouble(AppConfig.keyKbNeonGlow), closeTo(0.9, 0.001));

    await AppConfig.loadConfig();
    expect(AppConfig.kbThemeId, 'neon_outline');
    expect(AppConfig.kbNeonLed, isTrue);
    expect(AppConfig.kbNeonTapGlow, isFalse);
    expect(AppConfig.kbNeonSparkle, isTrue);
    expect(AppConfig.kbNeonGlow, closeTo(0.9, 0.001));
  });

  testWidgets('KeyboardThemeScreen displays Neon category and saves Neon options on Apply', (tester) async {
    tester.view.physicalSize = const Size(1080, 2400);
    tester.view.devicePixelRatio = 3.0;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    SharedPreferences.setMockInitialValues({});
    await AppConfig.loadConfig();

    await tester.pumpWidget(
      const MaterialApp(home: KeyboardThemeScreen()),
    );
    await tester.pumpAndSettle();

    expect(find.text('নিয়ন / RGB'), findsOneWidget);
    final neonTile = find.text('নিয়ন আউটলাইন').first;
    await Scrollable.ensureVisible(neonTile.evaluate().single, alignment: 0.5);
    await tester.pumpAndSettle();
    await tester.tap(neonTile);
    await tester.pumpAndSettle();

    final sheet = find.byType(BottomSheet);
    expect(sheet, findsOneWidget);
    expect(find.text('চলন্ত রংধনু (LED)'), findsOneWidget);
    expect(find.text('চাপলে আলো'), findsOneWidget);
    expect(find.text('ঝিকিমিকি'), findsOneWidget);
    expect(find.text('গ্লো তীব্রতা (Glow Intensity)'), findsOneWidget);

    // Toggle LED ON inside bottom sheet (not the main screen's key-border switch!)
    final ledSwitch = find.descendant(of: sheet, matching: find.byType(Switch)).first;
    await tester.tap(ledSwitch);
    await tester.pump();

    // Cancel -> does not persist neon_outline
    final cancelBtn = find.descendant(of: sheet, matching: find.text('বাতিল (Cancel)'));
    await tester.tap(cancelBtn);
    await tester.pumpAndSettle();
    expect(AppConfig.kbThemeId, 'default_dark');

    // Open Cyber Blue and Apply
    final cyberTile = find.text('সাইবার ব্লু').first;
    await Scrollable.ensureVisible(cyberTile.evaluate().single, alignment: 0.5);
    await tester.pumpAndSettle();
    await tester.tap(cyberTile);
    await tester.pumpAndSettle();

    final applyBtn = find.descendant(
      of: find.byType(BottomSheet),
      matching: find.text('প্রয়োগ করুন (Apply)'),
    );
    await tester.tap(applyBtn);
    await tester.pumpAndSettle();
    expect(AppConfig.kbThemeId, 'cyber_blue');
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
