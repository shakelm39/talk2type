import 'package:flutter/material.dart';

enum KeyboardThemeCategory { standard, neon }

enum NeonThemeStyle {
  none,
  neonOutline,
  neonPinkBlue,
  glossyJelly,
  rgbGlow,
  rgbGlowPhoto,
  cyberBlue,
}

class KeyboardThemePreset {
  final String id;
  final String name;
  final String nameBn;
  final Color backgroundColor;
  final Color keyColor;
  final Color keyShadowColor;
  final Color keyBorderColor;
  final Color keyTextColor;
  final Color specialKeyColor;
  final Color specialKeyTextColor;
  final Color accentColor;
  final Color toolbarIconColor;
  final bool isLight;
  final KeyboardThemeCategory category;
  final NeonThemeStyle neonStyle;
  final bool isRainbow;

  bool get isNeon => neonStyle != NeonThemeStyle.none;

  const KeyboardThemePreset({
    required this.id,
    required this.name,
    required this.nameBn,
    required this.backgroundColor,
    required this.keyColor,
    required this.keyShadowColor,
    required this.keyBorderColor,
    required this.keyTextColor,
    required this.specialKeyColor,
    required this.specialKeyTextColor,
    required this.accentColor,
    required this.toolbarIconColor,
    required this.isLight,
    this.category = KeyboardThemeCategory.standard,
    this.neonStyle = NeonThemeStyle.none,
    this.isRainbow = false,
  });
}

class KeyboardThemes {
  static const List<KeyboardThemePreset> presets = [
    KeyboardThemePreset(
      id: 'default_light',
      name: 'Default Light',
      nameBn: 'ডিফল্ট লাইট',
      backgroundColor: Color(0xFFECEFF4),
      keyColor: Color(0xFFFFFFFF),
      keyShadowColor: Color(0xFFB8C1CE),
      keyBorderColor: Color(0xFFCBD5E1),
      keyTextColor: Color(0xFF1E293B),
      specialKeyColor: Color(0xFFD5DCE6),
      specialKeyTextColor: Color(0xFF334155),
      accentColor: Color(0xFF2563EB),
      toolbarIconColor: Color(0xFF475569),
      isLight: true,
    ),
    KeyboardThemePreset(
      id: 'default_dark',
      name: 'Default Dark',
      nameBn: 'ডিফল্ট ডার্ক',
      backgroundColor: Color(0xFF1B1C1F),
      keyColor: Color(0xFF2E3035),
      keyShadowColor: Color(0xFF101113),
      keyBorderColor: Color(0xFF42454D),
      keyTextColor: Color(0xFFF1F5F9),
      specialKeyColor: Color(0xFF23252A),
      specialKeyTextColor: Color(0xFFCBD5E1),
      accentColor: Color(0xFF3B82F6),
      toolbarIconColor: Color(0xFFCBD5E1),
      isLight: false,
    ),
    KeyboardThemePreset(
      id: 'ayyzan_pink',
      name: 'Ayyzan Rose',
      nameBn: 'আয়জান পিংক',
      backgroundColor: Color(0xFF0B1120),
      keyColor: Color(0xFF2E172C),
      keyShadowColor: Color(0xFF060912),
      keyBorderColor: Color(0xFF6E225B),
      keyTextColor: Color(0xFFFFFFFF),
      specialKeyColor: Color(0xFF1A1E2E),
      specialKeyTextColor: Color(0xFFF472B6),
      accentColor: Color(0xFFFF0A7A),
      toolbarIconColor: Color(0xFFF472B6),
      isLight: false,
    ),
    KeyboardThemePreset(
      id: 'ocean_blue',
      name: 'Ocean Blue',
      nameBn: 'নীল সাগর',
      backgroundColor: Color(0xFF0C192C),
      keyColor: Color(0xFF172B49),
      keyShadowColor: Color(0xFF060E1A),
      keyBorderColor: Color(0xFF2E4E7E),
      keyTextColor: Color(0xFFF8FAFC),
      specialKeyColor: Color(0xFF11213A),
      specialKeyTextColor: Color(0xFF93C5FD),
      accentColor: Color(0xFF3B82F6),
      toolbarIconColor: Color(0xFF93C5FD),
      isLight: false,
    ),
    KeyboardThemePreset(
      id: 'emerald_green',
      name: 'Emerald Green',
      nameBn: 'সবুজ প্রকৃতি',
      backgroundColor: Color(0xFF091E16),
      keyColor: Color(0xFF133326),
      keyShadowColor: Color(0xFF04100B),
      keyBorderColor: Color(0xFF26654C),
      keyTextColor: Color(0xFFECFDF5),
      specialKeyColor: Color(0xFF0E261C),
      specialKeyTextColor: Color(0xFF6EE7B7),
      accentColor: Color(0xFF10B981),
      toolbarIconColor: Color(0xFF6EE7B7),
      isLight: false,
    ),
    KeyboardThemePreset(
      id: 'teal_breeze',
      name: 'Teal Breeze',
      nameBn: 'টিল ব্লু',
      backgroundColor: Color(0xFF0A1D20),
      keyColor: Color(0xFF13343A),
      keyShadowColor: Color(0xFF051012),
      keyBorderColor: Color(0xFF265F6A),
      keyTextColor: Color(0xFFF0FDFA),
      specialKeyColor: Color(0xFF0E282D),
      specialKeyTextColor: Color(0xFF5EEAD4),
      accentColor: Color(0xFF14B8A6),
      toolbarIconColor: Color(0xFF5EEAD4),
      isLight: false,
    ),
    KeyboardThemePreset(
      id: 'royal_purple',
      name: 'Royal Purple',
      nameBn: 'রয়্যাল পার্পল',
      backgroundColor: Color(0xFF140E24),
      keyColor: Color(0xFF241A40),
      keyShadowColor: Color(0xFF0A0713),
      keyBorderColor: Color(0xFF4A3780),
      keyTextColor: Color(0xFFF5F3FF),
      specialKeyColor: Color(0xFF1B1330),
      specialKeyTextColor: Color(0xFFC4B5FD),
      accentColor: Color(0xFF8B5CF6),
      toolbarIconColor: Color(0xFFC4B5FD),
      isLight: false,
    ),
    KeyboardThemePreset(
      id: 'sunset_orange',
      name: 'Sunset Orange',
      nameBn: 'সানসেট অরেঞ্জ',
      backgroundColor: Color(0xFF20120A),
      keyColor: Color(0xFF361E11),
      keyShadowColor: Color(0xFF120A05),
      keyBorderColor: Color(0xFF693C23),
      keyTextColor: Color(0xFFFFF7ED),
      specialKeyColor: Color(0xFF2A170D),
      specialKeyTextColor: Color(0xFFFDBA74),
      accentColor: Color(0xFFF97316),
      toolbarIconColor: Color(0xFFFDBA74),
      isLight: false,
    ),
    KeyboardThemePreset(
      id: 'amoled_black',
      name: 'AMOLED Black',
      nameBn: 'অ্যামোলেড ব্ল্যাক',
      backgroundColor: Color(0xFF000000),
      keyColor: Color(0xFF18181B),
      keyShadowColor: Color(0xFF000000),
      keyBorderColor: Color(0xFF2E2E36),
      keyTextColor: Color(0xFFFFFFFF),
      specialKeyColor: Color(0xFF0E0E11),
      specialKeyTextColor: Color(0xFFE4E4E7),
      accentColor: Color(0xFFE11D48),
      toolbarIconColor: Color(0xFFE4E4E7),
      isLight: false,
    ),
    KeyboardThemePreset(
      id: 'slate_grey',
      name: 'Slate Grey',
      nameBn: 'স্ল্যাট গ্রে',
      backgroundColor: Color(0xFF27272A),
      keyColor: Color(0xFF3F3F46),
      keyShadowColor: Color(0xFF18181B),
      keyBorderColor: Color(0xFF63636E),
      keyTextColor: Color(0xFFFAFAFA),
      specialKeyColor: Color(0xFF323238),
      specialKeyTextColor: Color(0xFFE4E4E7),
      accentColor: Color(0xFF0EA5E9),
      toolbarIconColor: Color(0xFFE4E4E7),
      isLight: false,
    ),
    // =========================================================================
    // NEON / RGB PRESETS
    // =========================================================================
    KeyboardThemePreset(
      id: 'neon_outline',
      name: 'Neon Outline',
      nameBn: 'নিয়ন আউটলাইন',
      backgroundColor: Color(0xFF06091A),
      keyColor: Color(0x10000000),
      keyShadowColor: Color(0xFF030510),
      keyBorderColor: Color(0xFF00E5FF),
      keyTextColor: Color(0xFFFFFFFF),
      specialKeyColor: Color(0x260F172A),
      specialKeyTextColor: Color(0xFFE0F2FE),
      accentColor: Color(0xFF00E5FF),
      toolbarIconColor: Color(0xFF38BDF8),
      isLight: false,
      category: KeyboardThemeCategory.neon,
      neonStyle: NeonThemeStyle.neonOutline,
      isRainbow: true,
    ),
    KeyboardThemePreset(
      id: 'neon_pink_blue',
      name: 'Neon Outline Pink-Blue',
      nameBn: 'নিয়ন পিংক-ব্লু',
      backgroundColor: Color(0xFF08081C),
      keyColor: Color(0x10000000),
      keyShadowColor: Color(0xFF040410),
      keyBorderColor: Color(0xFFFF1E8A),
      keyTextColor: Color(0xFFFFFFFF),
      specialKeyColor: Color(0x291E1B4B),
      specialKeyTextColor: Color(0xFFF5D0FE),
      accentColor: Color(0xFFFF1E8A),
      toolbarIconColor: Color(0xFF38BDF8),
      isLight: false,
      category: KeyboardThemeCategory.neon,
      neonStyle: NeonThemeStyle.neonPinkBlue,
      isRainbow: false,
    ),
    KeyboardThemePreset(
      id: 'glossy_jelly',
      name: 'Glossy Jelly',
      nameBn: 'গ্লসি জেলি',
      backgroundColor: Color(0xFF09071A),
      keyColor: Color(0xFF7C3AED),
      keyShadowColor: Color(0xFF050310),
      keyBorderColor: Color(0x80FFFFFF),
      keyTextColor: Color(0xFFFFFFFF),
      specialKeyColor: Color(0xFF3B0764),
      specialKeyTextColor: Color(0xFFFFFFFF),
      accentColor: Color(0xFFEC4899),
      toolbarIconColor: Color(0xFFF472B6),
      isLight: false,
      category: KeyboardThemeCategory.neon,
      neonStyle: NeonThemeStyle.glossyJelly,
      isRainbow: true,
    ),
    KeyboardThemePreset(
      id: 'rgb_glow',
      name: 'RGB Glow',
      nameBn: 'আরজিবি গ্লো',
      backgroundColor: Color(0xFF05050A),
      keyColor: Color(0xFF0A0B10),
      keyShadowColor: Color(0xFF000000),
      keyBorderColor: Color(0xFF22D3EE),
      keyTextColor: Color(0xFFFFFFFF),
      specialKeyColor: Color(0xFF0E1018),
      specialKeyTextColor: Color(0xFFE2E8F0),
      accentColor: Color(0xFF22D3EE),
      toolbarIconColor: Color(0xFF22D3EE),
      isLight: false,
      category: KeyboardThemeCategory.neon,
      neonStyle: NeonThemeStyle.rgbGlow,
      isRainbow: true,
    ),
    KeyboardThemePreset(
      id: 'rgb_glow_photo',
      name: 'RGB Glow on Photo',
      nameBn: 'ফটোতে আরজিবি গ্লো',
      backgroundColor: Color(0xFF0A0B14),
      keyColor: Color(0xCC090B12),
      keyShadowColor: Color(0xFF000000),
      keyBorderColor: Color(0xFFFF1E8A),
      keyTextColor: Color(0xFFFFFFFF),
      specialKeyColor: Color(0xD90E111C),
      specialKeyTextColor: Color(0xFFF1F5F9),
      accentColor: Color(0xFFFF1E8A),
      toolbarIconColor: Color(0xFFFFFFFF),
      isLight: false,
      category: KeyboardThemeCategory.neon,
      neonStyle: NeonThemeStyle.rgbGlowPhoto,
      isRainbow: true,
    ),
    KeyboardThemePreset(
      id: 'cyber_blue',
      name: 'Cyber Blue',
      nameBn: 'সাইবার ব্লু',
      backgroundColor: Color(0xFF080D2B),
      keyColor: Color(0x400C224A),
      keyShadowColor: Color(0xFF040718),
      keyBorderColor: Color(0xFF00F0FF),
      keyTextColor: Color(0xFFE0FCFF),
      specialKeyColor: Color(0x55102B5C),
      specialKeyTextColor: Color(0xFF7DD3FC),
      accentColor: Color(0xFF00F0FF),
      toolbarIconColor: Color(0xFF00F0FF),
      isLight: false,
      category: KeyboardThemeCategory.neon,
      neonStyle: NeonThemeStyle.cyberBlue,
      isRainbow: false,
    ),
  ];

  static List<KeyboardThemePreset> get standardPresets =>
      presets.where((p) => p.category == KeyboardThemeCategory.standard).toList();

  static List<KeyboardThemePreset> get neonPresets =>
      presets.where((p) => p.category == KeyboardThemeCategory.neon).toList();

  static Color neonColorAt(
    NeonThemeStyle style,
    double colFraction,
    int rowIndex,
    double ledPhase,
  ) {
    final x = colFraction.clamp(0.0, 1.0);
    final phase = ledPhase % 1.0;
    switch (style) {
      case NeonThemeStyle.neonOutline:
      case NeonThemeStyle.glossyJelly:
      case NeonThemeStyle.rgbGlow:
      case NeonThemeStyle.rgbGlowPhoto:
        final hue = ((x * 300.0) + (rowIndex * 18.0) + (phase * 360.0)) % 360.0;
        final sat = style == NeonThemeStyle.glossyJelly ? 0.88 : 0.96;
        return HSVColor.fromAHSV(1.0, hue, sat, 1.0).toColor();
      case NeonThemeStyle.neonPinkBlue:
        final v = (x + rowIndex * 0.08 + phase) % 1.0;
        final wave = 1.0 - ((v * 2.0) - 1.0).abs();
        const pink = Color(0xFFFF1E8A);
        const violet = Color(0xFF8B5CF6);
        const cyan = Color(0xFF00D4FF);
        return wave < 0.5
            ? Color.lerp(pink, violet, wave * 2.0)!
            : Color.lerp(violet, cyan, (wave - 0.5) * 2.0)!;
      case NeonThemeStyle.cyberBlue:
        final v = (x * 0.7 + rowIndex * 0.1 + phase) % 1.0;
        final wave = 1.0 - ((v * 2.0) - 1.0).abs();
        return Color.lerp(const Color(0xFF00F0FF), const Color(0xFF38BDF8), wave)!;
      case NeonThemeStyle.none:
        return const Color(0xFF3B82F6);
    }
  }

  static const List<String> customAccentHexChoices = [
    '#FF0A7A',
    '#3B82F6',
    '#10B981',
    '#14B8A6',
    '#8B5CF6',
    '#F97316',
    '#E11D48',
  ];

  static KeyboardThemePreset getById(String id) {
    for (final p in presets) {
      if (p.id == id) return p;
    }
    return presets[1]; // default_dark
  }

  static Color parseHexColor(String hex) {
    final cleaned = hex.replaceAll('#', '');
    if (cleaned.length == 6) {
      return Color(int.parse('FF$cleaned', radix: 16));
    }
    if (cleaned.length == 8) {
      return Color(int.parse(cleaned, radix: 16));
    }
    return const Color(0xFFFF0A7A);
  }
}
