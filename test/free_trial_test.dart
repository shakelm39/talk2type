import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:voiceflow_ai/core/config/app_config.dart';
import 'package:voiceflow_ai/core/config/plan_limits.dart';
import 'package:voiceflow_ai/core/services/free_trial_service.dart';
import 'package:voiceflow_ai/core/services/license_service.dart';
import 'package:voiceflow_ai/presentation/screens/upgrade_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('FreeTrialService.parseHubPayload parses license.ayyzan.com demo & serverTime', () {
    final payload = FreeTrialService.parseHubPayload({
      'success': true,
      'appId': 'talk2type',
      'demo': {'enabled': false, 'days': 1},
      'serverTime': 1796296387,
    });
    expect(payload, isNotNull);
    expect(payload!.enabled, isFalse);
    expect(payload.days, 1.0);
    expect(payload.serverTimeMs, 1796296387000);

    final activePayload = FreeTrialService.parseHubPayload({
      'demo': {
        'enabled': true,
        'days': 3,
        'hours': 0,
        'dailyLimit': 15,
        'endAt': '2026-12-10T00:00:00Z',
      },
      'serverTime': 1796296387,
    });
    expect(activePayload, isNotNull);
    expect(activePayload!.enabled, isTrue);
    expect(activePayload.days, 3.0);
    expect(activePayload.dailyLimit, 15);
    expect(activePayload.endAtMs, DateTime.parse('2026-12-10T00:00:00Z').millisecondsSinceEpoch);
  });

  test('AppConfig + LicenseService enforce Hub demo schedule dynamically without breaking defaults', () async {
    SharedPreferences.setMockInitialValues({});
    await AppConfig.loadConfig();

    // Default: demo disabled -> unlimited days, 20 daily limit
    expect(AppConfig.demoEnabled, isFalse);
    expect(AppConfig.isFreeTrialLocked, isFalse);
    expect(PlanLimits.effectiveFreeDailyLimit, 20);

    // Hub enables 2-day demo with serverTime anchored to current time
    final startSec = (DateTime.now().millisecondsSinceEpoch ~/ 1000) + 10;
    await LicenseService.instance.applyHubAppInfoForTesting({
      'demo': {'enabled': true, 'days': 2, 'dailyLimit': 10},
      'serverTime': startSec,
    });
    expect(AppConfig.demoEnabled, isTrue);
    expect(AppConfig.trialStartedAtMs, startSec * 1000);
    expect(AppConfig.isFreeTrialLocked, isFalse);
    expect(PlanLimits.effectiveFreeDailyLimit, 10);

    // Move serverTime forward past 2 days -> trial immediately locks
    await LicenseService.instance.applyHubAppInfoForTesting({
      'demo': {'enabled': true, 'days': 2, 'dailyLimit': 10},
      'serverTime': startSec + (2 * 86400) + 60,
    });
    expect(AppConfig.isFreeTrialLocked, isTrue);

    // Admin extends demo to 7 days on Hub -> unlocks cleanly!
    await LicenseService.instance.applyHubAppInfoForTesting({
      'demo': {'enabled': true, 'days': 7},
      'serverTime': startSec + (2 * 86400) + 120,
    });
    expect(AppConfig.isFreeTrialLocked, isFalse);
    expect(PlanLimits.effectiveFreeDailyLimit, 20);

    // Admin disables demo schedule -> reverts seamlessly to lifetime free (20/day)
    await LicenseService.instance.applyHubAppInfoForTesting({
      'demo': {'enabled': false, 'days': 1},
      'serverTime': startSec + (2 * 86400) + 180,
    });
    expect(AppConfig.demoEnabled, isFalse);
    expect(AppConfig.isFreeTrialLocked, isFalse);
  });

  testWidgets('UpgradeScreen(isTrialLocked: true) shows expiry lock notice and Pro activation actions', (tester) async {
    final nowMs = DateTime.now().millisecondsSinceEpoch;
    SharedPreferences.setMockInitialValues({
      AppConfig.keyDemoEnabled: true,
      AppConfig.keyDemoDays: 1.0,
      AppConfig.keyTrialStartedAtMs: nowMs - (2 * 86400 * 1000),
      AppConfig.keyMaxSeenTimeMs: nowMs,
    });
    await AppConfig.loadConfig();
    AppConfig.isPro = false;

    await tester.pumpWidget(
      const MaterialApp(home: UpgradeScreen(isTrialLocked: true)),
    );
    await tester.pump();

    expect(find.text('আপনার ফ্রি ট্রায়ালের মেয়াদ শেষ হয়েছে'), findsOneWidget);
    expect(find.text('আমার লাইসেন্স কী আছে (অ্যাক্টিভেট করুন)'), findsOneWidget);
    expect(find.text('প্রো লাইসেন্স কিনুন (Buy Pro Now)'), findsOneWidget);
  });
}
