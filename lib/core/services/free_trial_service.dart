import 'dart:math' as math;

class FreeTrialStatus {
  final bool isScheduleActive;
  final bool isExpired;
  final bool isBeforeWindow;
  final int expiresAtMs;
  final int startAtMs;
  final int remainingMs;

  const FreeTrialStatus({
    required this.isScheduleActive,
    required this.isExpired,
    required this.isBeforeWindow,
    required this.expiresAtMs,
    required this.startAtMs,
    required this.remainingMs,
  });

  bool get isLocked => isScheduleActive && (isExpired || isBeforeWindow);

  String formatRemainingBn() {
    if (!isScheduleActive || remainingMs < 0) return '';
    if (isBeforeWindow) return 'শীঘ্রই শুরু হবে';
    if (isExpired || remainingMs == 0) return 'মেয়াদ শেষ';

    final totalMinutes = (remainingMs / 60000).ceil();
    final days = totalMinutes ~/ (24 * 60);
    final hours = (totalMinutes % (24 * 60)) ~/ 60;
    final mins = totalMinutes % 60;

    if (days > 0) {
      return hours > 0
          ? '${_toBn(days)} দিন ${_toBn(hours)} ঘণ্টা'
          : '${_toBn(days)} দিন';
    }
    if (hours > 0) {
      return mins > 0
          ? '${_toBn(hours)} ঘণ্টা ${_toBn(mins)} মিনিট'
          : '${_toBn(hours)} ঘণ্টা';
    }
    return '${_toBn(math.max(1, mins))} মিনিট';
  }

  static String _toBn(int n) {
    const en = ['0', '1', '2', '3', '4', '5', '6', '7', '8', '9'];
    const bn = ['০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯'];
    var s = n.toString();
    for (var i = 0; i < 10; i++) {
      s = s.replaceAll(en[i], bn[i]);
    }
    return s;
  }
}

class HubDemoPayload {
  final bool enabled;
  final double days;
  final double hours;
  final int dailyLimit;
  final int startAtMs;
  final int endAtMs;
  final int serverTimeMs;

  const HubDemoPayload({
    required this.enabled,
    required this.days,
    required this.hours,
    required this.dailyLimit,
    required this.startAtMs,
    required this.endAtMs,
    required this.serverTimeMs,
  });
}

class FreeTrialService {
  static const int msPerHour = 3600 * 1000;
  static const int msPerDay = 24 * msPerHour;

  /// Computes trusted current wall-clock ms without allowing backward device clock cheating.
  static int computeTrustedNowMs({
    required int deviceNowMs,
    required int serverClockOffsetMs,
    required int maxSeenTimeMs,
  }) {
    final adjusted = deviceNowMs + serverClockOffsetMs;
    return math.max(adjusted, maxSeenTimeMs);
  }

  /// Parses Hub timestamps: accepts epoch seconds, epoch ms, numeric strings, or ISO-8601 strings.
  static int parseEpochMs(dynamic raw) {
    if (raw == null) return 0;
    if (raw is int) {
      if (raw <= 0) return 0;
      return raw < 1000000000000 ? raw * 1000 : raw;
    }
    if (raw is num) {
      final v = raw.round();
      if (v <= 0) return 0;
      return v < 1000000000000 ? v * 1000 : v;
    }
    if (raw is String) {
      final s = raw.trim();
      if (s.isEmpty) return 0;
      final n = num.tryParse(s);
      if (n != null) {
        final v = n.round();
        if (v <= 0) return 0;
        return v < 1000000000000 ? v * 1000 : v;
      }
      final dt = DateTime.tryParse(s);
      if (dt != null) return dt.millisecondsSinceEpoch;
    }
    return 0;
  }

  static double parseDouble(dynamic raw, {double fallback = 0.0}) {
    if (raw == null) return fallback;
    if (raw is num) return raw.toDouble();
    if (raw is String) return double.tryParse(raw.trim()) ?? fallback;
    return fallback;
  }

  static int parseInt(dynamic raw, {int fallback = 0}) {
    if (raw == null) return fallback;
    if (raw is num) return raw.toInt();
    if (raw is String) return int.tryParse(raw.trim()) ?? fallback;
    return fallback;
  }

  /// Parses Hub /v1/apps/{appId}/info payload cleanly across nested `demo` and alias keys.
  static HubDemoPayload? parseHubPayload(Map<dynamic, dynamic> data) {
    final demoRaw = data['demo'] ?? data['freeTrial'] ?? data['free_trial'];
    final Map<dynamic, dynamic>? demoMap =
        demoRaw is Map ? demoRaw : null;

    if (demoMap == null &&
        !data.containsKey('demoEnabled') &&
        !data.containsKey('demo_enabled')) {
      return null;
    }

    final enabledRaw = demoMap?['enabled'] ??
        data['demoEnabled'] ??
        data['demo_enabled'];
    final enabled = enabledRaw == true ||
        enabledRaw == 1 ||
        enabledRaw?.toString().toLowerCase() == 'true';

    final days = parseDouble(
      demoMap?['days'] ??
          demoMap?['trialDays'] ??
          demoMap?['trial_days'] ??
          data['demoDays'] ??
          data['freeTrialDays'],
      fallback: 1.0,
    );

    final hours = parseDouble(
      demoMap?['hours'] ??
          demoMap?['trialHours'] ??
          demoMap?['trial_hours'] ??
          data['demoHours'],
      fallback: 0.0,
    );

    final dailyLimit = parseInt(
      demoMap?['dailyLimit'] ??
          demoMap?['daily_limit'] ??
          data['freeDailyLimit'] ??
          data['free_daily_limit'],
      fallback: 0,
    );

    final startAtMs = parseEpochMs(
      demoMap?['startAt'] ??
          demoMap?['start_at'] ??
          demoMap?['startsAt'] ??
          demoMap?['starts_at'] ??
          data['demoStartAt'],
    );

    final endAtMs = parseEpochMs(
      demoMap?['endAt'] ??
          demoMap?['end_at'] ??
          demoMap?['endsAt'] ??
          demoMap?['ends_at'] ??
          demoMap?['until'] ??
          data['demoEndAt'],
    );

    final serverTimeMs = parseEpochMs(
      data['serverTime'] ?? data['server_time'] ?? demoMap?['serverTime'],
    );

    return HubDemoPayload(
      enabled: enabled,
      days: days,
      hours: hours,
      dailyLimit: dailyLimit,
      startAtMs: startAtMs,
      endAtMs: endAtMs,
      serverTimeMs: serverTimeMs,
    );
  }

  /// Evaluates free trial state purely from inputs (matching Kotlin FreeTrialManager.evaluate).
  static FreeTrialStatus evaluate({
    required bool isPro,
    required bool enableLicenseCheck,
    required bool demoEnabled,
    required double demoDays,
    double demoHours = 0.0,
    int demoStartAtMs = 0,
    int demoEndAtMs = 0,
    required int trialStartedAtMs,
    required int nowMs,
  }) {
    if (!enableLicenseCheck || isPro || !demoEnabled) {
      return const FreeTrialStatus(
        isScheduleActive: false,
        isExpired: false,
        isBeforeWindow: false,
        expiresAtMs: 0,
        startAtMs: 0,
        remainingMs: -1,
      );
    }

    if (demoStartAtMs > 0 && nowMs < demoStartAtMs) {
      return FreeTrialStatus(
        isScheduleActive: true,
        isExpired: false,
        isBeforeWindow: true,
        expiresAtMs: demoEndAtMs,
        startAtMs: demoStartAtMs,
        remainingMs: 0,
      );
    }

    final int durationMs;
    if (demoHours > 0) {
      durationMs = (demoHours * msPerHour).round();
    } else if (demoDays > 0) {
      durationMs = (demoDays * msPerDay).round();
    } else {
      durationMs = 0;
    }

    final int effectiveStart = trialStartedAtMs > 0
        ? trialStartedAtMs
        : (demoStartAtMs > 0 ? demoStartAtMs : nowMs);

    final int relativeEnd = durationMs > 0
        ? effectiveStart + durationMs
        : (demoEndAtMs > 0 ? demoEndAtMs : effectiveStart);

    int expiresAtMs;
    if (demoEndAtMs > 0 && durationMs > 0) {
      expiresAtMs = math.min(demoEndAtMs, relativeEnd);
    } else if (demoEndAtMs > 0) {
      expiresAtMs = demoEndAtMs;
    } else {
      expiresAtMs = relativeEnd;
    }

    final isExpired = durationMs <= 0 && demoEndAtMs <= 0
        ? true
        : (expiresAtMs > 0 && nowMs >= expiresAtMs);
    final remainingMs = isExpired ? 0 : math.max(0, expiresAtMs - nowMs);

    return FreeTrialStatus(
      isScheduleActive: true,
      isExpired: isExpired,
      isBeforeWindow: false,
      expiresAtMs: expiresAtMs,
      startAtMs: effectiveStart,
      remainingMs: remainingMs,
    );
  }
}
