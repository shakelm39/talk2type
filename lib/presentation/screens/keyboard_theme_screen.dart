import 'dart:io';
import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import '../../core/config/app_config.dart';
import '../../core/constants/app_colors.dart';
import '../../core/native/native_bridge.dart';
import '../../core/theme/keyboard_themes.dart';

class KeyboardThemeScreen extends StatefulWidget {
  const KeyboardThemeScreen({super.key});

  @override
  State<KeyboardThemeScreen> createState() => _KeyboardThemeScreenState();
}

class _KeyboardThemeScreenState extends State<KeyboardThemeScreen> {
  String _activeThemeId = AppConfig.kbThemeId;
  bool _keyBorders = AppConfig.kbKeyBorders;
  String? _bgPath = AppConfig.kbThemeBgPath;
  String? _bgRawPath = AppConfig.kbThemeBgRawPath;
  double _brightness = AppConfig.kbThemeBgBrightness;
  double _blur = AppConfig.kbThemeBgBlur;
  String _accentHex = AppConfig.kbThemeAccent;
  bool _neonLed = AppConfig.kbNeonLed;
  bool _neonTapGlow = AppConfig.kbNeonTapGlow;
  bool _neonSparkle = AppConfig.kbNeonSparkle;
  double _neonGlowIntensity = AppConfig.kbNeonGlow;

  @override
  void initState() {
    super.initState();
    _syncFromConfig();
  }

  Future<void> _syncFromConfig() async {
    await AppConfig.loadConfig();
    if (!mounted) return;
    setState(() {
      _activeThemeId = AppConfig.kbThemeId;
      _keyBorders = AppConfig.kbKeyBorders;
      _bgPath = AppConfig.kbThemeBgPath;
      _bgRawPath = AppConfig.kbThemeBgRawPath;
      _brightness = AppConfig.kbThemeBgBrightness;
      _blur = AppConfig.kbThemeBgBlur;
      _accentHex = AppConfig.kbThemeAccent;
      _neonLed = AppConfig.kbNeonLed;
      _neonTapGlow = AppConfig.kbNeonTapGlow;
      _neonSparkle = AppConfig.kbNeonSparkle;
      _neonGlowIntensity = AppConfig.kbNeonGlow;
    });
  }

  Future<void> _openPresetPreviewSheet(KeyboardThemePreset preset) async {
    bool draftBorders = _keyBorders;
    bool draftLed = _neonLed;
    bool draftTapGlow = _neonTapGlow;
    bool draftSparkle = _neonSparkle;
    double draftGlow = _neonGlowIntensity;
    String? draftBgPath = _bgPath;

    final applied = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      backgroundColor: AppColors.surface,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(22)),
      ),
      builder: (sheetCtx) {
        return StatefulBuilder(
          builder: (ctx, setSheetState) {
            final hasPhotoForPreset =
                preset.neonStyle == NeonThemeStyle.rgbGlowPhoto &&
                draftBgPath != null &&
                File(draftBgPath!).existsSync();

            return SafeArea(
              child: ConstrainedBox(
                constraints: BoxConstraints(
                  maxHeight: MediaQuery.of(ctx).size.height * 0.88,
                ),
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(16, 12, 16, 14),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Flexible(
                        child: SingleChildScrollView(
                          child: Column(
                            mainAxisSize: MainAxisSize.min,
                            crossAxisAlignment: CrossAxisAlignment.stretch,
                            children: [
                              Center(
                                child: Container(
                                  width: 40,
                                  height: 4,
                                  decoration: BoxDecoration(
                                    color: Colors.white24,
                                    borderRadius: BorderRadius.circular(2),
                                  ),
                                ),
                              ),
                              const SizedBox(height: 10),
                              Row(
                                children: [
                                  Expanded(
                                    child: Column(
                                      crossAxisAlignment: CrossAxisAlignment.start,
                                      children: [
                                        Text(
                                          preset.nameBn,
                                          style: const TextStyle(
                                            fontSize: 17,
                                            fontWeight: FontWeight.bold,
                                            color: AppColors.textPrimary,
                                          ),
                                        ),
                                        Text(
                                          preset.name,
                                          style: const TextStyle(
                                            fontSize: 12,
                                            color: AppColors.textSecondary,
                                          ),
                                        ),
                                      ],
                                    ),
                                  ),
                                  Container(
                                    width: 24,
                                    height: 24,
                                    decoration: BoxDecoration(
                                      color: preset.accentColor,
                                      shape: BoxShape.circle,
                                      border: Border.all(color: Colors.white38),
                                    ),
                                  ),
                                ],
                              ),
                              const SizedBox(height: 12),
                              ClipRRect(
                                borderRadius: BorderRadius.circular(14),
                                child: AspectRatio(
                                  aspectRatio: 16 / 9.8,
                                  child: Stack(
                                    fit: StackFit.expand,
                                    children: [
                                      if (hasPhotoForPreset)
                                        Image.file(File(draftBgPath!), fit: BoxFit.cover),
                                      _NeonAnimatedPreviewWrapper(
                                        animate: preset.isNeon && (draftLed || draftSparkle),
                                        builder: (phase) => _KeyboardMiniPreview(
                                          preset: preset,
                                          keyBorders: draftBorders,
                                          isPhotoBackground: hasPhotoForPreset,
                                          ledPhase: draftLed ? phase : 0.0,
                                          sparklePhase: phase,
                                          neonSparkle: draftSparkle,
                                          neonGlowIntensity: draftGlow,
                                        ),
                                      ),
                                    ],
                                  ),
                                ),
                              ),
                              const SizedBox(height: 10),
                              if (!preset.isNeon)
                                _buildSwitchTile(
                                  title: "কি বর্ডার (Key borders)",
                                  subtitle: "প্রতিটি বাটনের চারপাশে বর্ডার ও শ্যাডো",
                                  value: draftBorders,
                                  accentColor: preset.accentColor,
                                  onChanged: (v) => setSheetState(() => draftBorders = v),
                                )
                              else ...[
                                if (preset.neonStyle == NeonThemeStyle.rgbGlowPhoto) ...[
                                  OutlinedButton.icon(
                                    onPressed: () async {
                                      final picked = await NativeBridge.pickKeyboardThemeImage();
                                      if (picked != null && picked.isNotEmpty) {
                                        setSheetState(() => draftBgPath = picked);
                                      }
                                    },
                                    icon: const Icon(Icons.photo_library_rounded, size: 18),
                                    label: Text(
                                      hasPhotoForPreset
                                          ? "ব্যাকগ্রাউন্ড ছবি পরিবর্তন করুন"
                                          : "গ্যালারি থেকে ছবি বাছুন",
                                    ),
                                  ),
                                  const SizedBox(height: 8),
                                ],
                                _buildSwitchTile(
                                  title: "চলন্ত রংধনু (LED)",
                                  subtitle: "রংগুলো ধীরে ধীরে বাটনের উপর ঘুরে বেড়াবে (~৬ সেকেন্ড)",
                                  value: draftLed,
                                  accentColor: preset.accentColor,
                                  onChanged: (v) => setSheetState(() => draftLed = v),
                                ),
                                const SizedBox(height: 8),
                                _buildSwitchTile(
                                  title: "চাপলে আলো",
                                  subtitle: "বাটনে চাপ দিলে আরও উজ্জ্বল গ্লো হবে",
                                  value: draftTapGlow,
                                  accentColor: preset.accentColor,
                                  onChanged: (v) => setSheetState(() => draftTapGlow = v),
                                ),
                                const SizedBox(height: 8),
                                _buildSwitchTile(
                                  title: "ঝিকিমিকি",
                                  subtitle: "ব্যাকগ্রাউন্ডে হালকা তারার মতো কণা ঝিকমিক করবে",
                                  value: draftSparkle,
                                  accentColor: preset.accentColor,
                                  onChanged: (v) => setSheetState(() => draftSparkle = v),
                                ),
                                const SizedBox(height: 8),
                                Container(
                                  padding: const EdgeInsets.fromLTRB(14, 8, 14, 4),
                                  decoration: BoxDecoration(
                                    color: AppColors.background,
                                    borderRadius: BorderRadius.circular(12),
                                    border: Border.all(color: AppColors.surfaceLight),
                                  ),
                                  child: Column(
                                    crossAxisAlignment: CrossAxisAlignment.start,
                                    children: [
                                      Row(
                                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                                        children: [
                                          const Expanded(
                                            child: Text(
                                              "গ্লো তীব্রতা (Glow Intensity)",
                                              maxLines: 1,
                                              overflow: TextOverflow.ellipsis,
                                              style: TextStyle(
                                                fontSize: 13.5,
                                                fontWeight: FontWeight.w600,
                                                color: AppColors.textPrimary,
                                              ),
                                            ),
                                          ),
                                          const SizedBox(width: 8),
                                          Text(
                                            "${(draftGlow * 100).round()}%",
                                            style: TextStyle(
                                              fontSize: 12.5,
                                              fontWeight: FontWeight.bold,
                                              color: preset.accentColor,
                                            ),
                                          ),
                                        ],
                                      ),
                                      Slider(
                                        value: draftGlow.clamp(0.15, 1.0),
                                        min: 0.15,
                                        max: 1.0,
                                        activeColor: preset.accentColor,
                                        onChanged: (v) => setSheetState(() => draftGlow = v),
                                      ),
                                    ],
                                  ),
                                ),
                              ],
                            ],
                          ),
                        ),
                      ),
                      const SizedBox(height: 12),
                      Row(
                        children: [
                          Expanded(
                            child: OutlinedButton(
                              onPressed: () => Navigator.of(sheetCtx).pop(false),
                              child: const Text("বাতিল (Cancel)"),
                            ),
                          ),
                          const SizedBox(width: 12),
                          Expanded(
                            child: ElevatedButton(
                              onPressed: () => Navigator.of(sheetCtx).pop(true),
                              style: ElevatedButton.styleFrom(
                                backgroundColor: preset.accentColor,
                              ),
                              child: const Text("প্রয়োগ করুন (Apply)"),
                            ),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
              ),
            );
          },
        );
      },
    );

    if (applied == true) {
      final int? newVer = (draftBgPath != null && draftBgPath != _bgPath)
          ? DateTime.now().millisecondsSinceEpoch
          : null;
      await AppConfig.saveKbTheme(
        themeId: preset.id,
        keyBorders: preset.isNeon ? true : draftBorders,
        bgPath: draftBgPath != _bgPath ? draftBgPath : null,
        bgVersion: newVer,
        neonLed: preset.isNeon ? draftLed : null,
        neonTapGlow: preset.isNeon ? draftTapGlow : null,
        neonSparkle: preset.isNeon ? draftSparkle : null,
        neonGlow: preset.isNeon ? draftGlow : null,
      );
      if (!mounted) return;
      setState(() {
        _activeThemeId = preset.id;
        _keyBorders = preset.isNeon ? true : draftBorders;
        if (draftBgPath != null) _bgPath = draftBgPath;
        if (preset.isNeon) {
          _neonLed = draftLed;
          _neonTapGlow = draftTapGlow;
          _neonSparkle = draftSparkle;
          _neonGlowIntensity = draftGlow;
        }
      });
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text("${preset.nameBn} থিম সেট হয়েছে — পরের বার কিবোর্ড খুললেই দেখাবে"),
          backgroundColor: AppColors.success,
          duration: const Duration(seconds: 2),
        ),
      );
    }
  }

  Widget _buildSwitchTile({
    required String title,
    required String subtitle,
    required bool value,
    required Color accentColor,
    required ValueChanged<bool> onChanged,
  }) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
      decoration: BoxDecoration(
        color: AppColors.background,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: AppColors.surfaceLight),
      ),
      child: Row(
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: const TextStyle(
                    fontSize: 14,
                    fontWeight: FontWeight.w600,
                    color: AppColors.textPrimary,
                  ),
                ),
                Text(
                  subtitle,
                  style: const TextStyle(fontSize: 11.5, color: AppColors.textSecondary),
                ),
              ],
            ),
          ),
          Switch(
            value: value,
            activeTrackColor: accentColor,
            onChanged: onChanged,
          ),
        ],
      ),
    );
  }

  Future<void> _pickAndEditPhoto() async {
    final pickedPath = await NativeBridge.pickKeyboardThemeImage();
    if (pickedPath == null || pickedPath.isEmpty) return;
    if (!mounted) return;
    await _openCustomPhotoEditorSheet(pickedPath);
  }

  Future<void> _openCustomPhotoEditorSheet(String rawImagePath) async {
    double draftBrightness = _brightness;
    double draftBlur = _blur;
    bool draftBorders = _keyBorders;
    String draftAccentHex = _accentHex;
    bool isSaving = false;
    final GlobalKey cropBoundaryKey = GlobalKey();
    final TransformationController transformCtrl = TransformationController();

    final applied = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      enableDrag: false,
      backgroundColor: AppColors.surface,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(22)),
      ),
      builder: (sheetCtx) {
        return StatefulBuilder(
          builder: (ctx, setSheetState) {
            final accentColor = KeyboardThemes.parseHexColor(draftAccentHex);
            final photoPreset = KeyboardThemePreset(
              id: 'custom_photo',
              name: 'Custom Photo',
              nameBn: 'কাস্টম ছবি',
              backgroundColor: const Color(0xFF121318),
              keyColor: const Color(0x88181A22),
              keyShadowColor: const Color(0x66000000),
              keyBorderColor: const Color(0x40FFFFFF),
              keyTextColor: Colors.white,
              specialKeyColor: const Color(0xA612141B),
              specialKeyTextColor: const Color(0xFFE2E8F0),
              accentColor: accentColor,
              toolbarIconColor: Colors.white,
              isLight: false,
            );

            return SafeArea(
              child: Padding(
                padding: const EdgeInsets.fromLTRB(16, 14, 16, 18),
                child: SingleChildScrollView(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      const Text(
                        "কাস্টম ব্যাকগ্রাউন্ড প্রিভিউ",
                        style: TextStyle(
                          fontSize: 17,
                          fontWeight: FontWeight.bold,
                          color: AppColors.textPrimary,
                        ),
                      ),
                      const SizedBox(height: 2),
                      const Text(
                        "ছবিটি ড্র্যাগ ও জুম করে ক্রপ করুন, তারপর ব্রাইটনেস ও ব্লার ঠিক করুন",
                        style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                      ),
                      const SizedBox(height: 12),
                      ClipRRect(
                        borderRadius: BorderRadius.circular(14),
                        child: AspectRatio(
                          aspectRatio: 16 / 10.5,
                          child: Stack(
                            fit: StackFit.expand,
                            children: [
                              RepaintBoundary(
                                key: cropBoundaryKey,
                                child: ClipRect(
                                  child: Stack(
                                    fit: StackFit.expand,
                                    children: [
                                      ImageFiltered(
                                        imageFilter: ui.ImageFilter.blur(
                                          sigmaX: draftBlur,
                                          sigmaY: draftBlur,
                                        ),
                                        child: InteractiveViewer(
                                          transformationController: transformCtrl,
                                          minScale: 1.0,
                                          maxScale: 4.0,
                                          boundaryMargin: const EdgeInsets.all(80),
                                          child: Image.file(
                                            File(rawImagePath),
                                            fit: BoxFit.cover,
                                            width: double.infinity,
                                            height: double.infinity,
                                          ),
                                        ),
                                      ),
                                      IgnorePointer(
                                        child: Container(
                                          color: Colors.black.withValues(
                                            alpha: (1.0 - draftBrightness).clamp(0.0, 0.85),
                                          ),
                                        ),
                                      ),
                                    ],
                                  ),
                                ),
                              ),
                              IgnorePointer(
                                child: _KeyboardMiniPreview(
                                  preset: photoPreset,
                                  keyBorders: draftBorders,
                                  isPhotoBackground: true,
                                ),
                              ),
                            ],
                          ),
                        ),
                      ),
                      const SizedBox(height: 12),

                      // Brightness Slider
                      Row(
                        children: [
                          const Icon(Icons.brightness_6_rounded, size: 18, color: AppColors.textSecondary),
                          const SizedBox(width: 8),
                          const Text("ব্রাইটনেস", style: TextStyle(fontSize: 13, color: AppColors.textPrimary)),
                          Expanded(
                            child: Slider(
                              value: draftBrightness,
                              min: 0.20,
                              max: 1.0,
                              activeColor: accentColor,
                              onChanged: (v) => setSheetState(() => draftBrightness = v),
                            ),
                          ),
                          SizedBox(
                            width: 38,
                            child: Text(
                              "${(draftBrightness * 100).round()}%",
                              style: const TextStyle(fontSize: 12, color: AppColors.textSecondary),
                            ),
                          ),
                        ],
                      ),

                      // Blur Slider
                      Row(
                        children: [
                          const Icon(Icons.blur_on_rounded, size: 18, color: AppColors.textSecondary),
                          const SizedBox(width: 8),
                          const Text("ব্লার (Blur)", style: TextStyle(fontSize: 13, color: AppColors.textPrimary)),
                          Expanded(
                            child: Slider(
                              value: draftBlur,
                              min: 0.0,
                              max: 18.0,
                              activeColor: accentColor,
                              onChanged: (v) => setSheetState(() => draftBlur = v),
                            ),
                          ),
                          SizedBox(
                            width: 38,
                            child: Text(
                              "${draftBlur.round()}px",
                              style: const TextStyle(fontSize: 12, color: AppColors.textSecondary),
                            ),
                          ),
                        ],
                      ),

                      // Accent color choices
                      Row(
                        children: [
                          const Text("অ্যাকসেন্ট:", style: TextStyle(fontSize: 13, color: AppColors.textPrimary)),
                          const SizedBox(width: 10),
                          ...KeyboardThemes.customAccentHexChoices.map((hex) {
                            final c = KeyboardThemes.parseHexColor(hex);
                            final selected = draftAccentHex == hex;
                            return GestureDetector(
                              onTap: () => setSheetState(() => draftAccentHex = hex),
                              child: Container(
                                margin: const EdgeInsets.only(right: 8),
                                width: 26,
                                height: 26,
                                decoration: BoxDecoration(
                                  color: c,
                                  shape: BoxShape.circle,
                                  border: Border.all(
                                    color: selected ? Colors.white : Colors.white24,
                                    width: selected ? 2.5 : 1,
                                  ),
                                ),
                              ),
                            );
                          }),
                        ],
                      ),
                      const SizedBox(height: 10),

                      // Key borders toggle
                      Row(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          const Text(
                            "কি বর্ডার (Key borders)",
                            style: TextStyle(fontSize: 13.5, fontWeight: FontWeight.w600, color: AppColors.textPrimary),
                          ),
                          Switch(
                            value: draftBorders,
                            activeTrackColor: accentColor,
                            onChanged: (v) => setSheetState(() => draftBorders = v),
                          ),
                        ],
                      ),
                      const SizedBox(height: 12),

                      Row(
                        children: [
                          Expanded(
                            child: OutlinedButton(
                              onPressed: isSaving ? null : () => Navigator.of(sheetCtx).pop(false),
                              child: const Text("বাতিল (Cancel)"),
                            ),
                          ),
                          const SizedBox(width: 12),
                          Expanded(
                            child: ElevatedButton(
                              onPressed: isSaving
                                  ? null
                                  : () async {
                                      setSheetState(() => isSaving = true);
                                      try {
                                        final boundary = cropBoundaryKey.currentContext?.findRenderObject()
                                            as RenderRepaintBoundary?;
                                        if (boundary != null) {
                                          final img = await boundary.toImage(pixelRatio: 2.0);
                                          final byteData = await img.toByteData(format: ui.ImageByteFormat.png);
                                          img.dispose();
                                          if (byteData != null) {
                                            final pngBytes = byteData.buffer.asUint8List();
                                            final savedBgPath = await NativeBridge.saveKeyboardThemePhoto(pngBytes);
                                            if (savedBgPath != null) {
                                              final ver = DateTime.now().millisecondsSinceEpoch;
                                              await AppConfig.saveKbTheme(
                                                themeId: 'custom_photo',
                                                keyBorders: draftBorders,
                                                bgPath: savedBgPath,
                                                bgRawPath: rawImagePath,
                                                bgVersion: ver,
                                                brightness: draftBrightness,
                                                blur: draftBlur,
                                                accentHex: draftAccentHex,
                                              );
                                              if (mounted) {
                                                setState(() {
                                                  _activeThemeId = 'custom_photo';
                                                  _keyBorders = draftBorders;
                                                  _bgPath = savedBgPath;
                                                  _bgRawPath = rawImagePath;
                                                  _brightness = draftBrightness;
                                                  _blur = draftBlur;
                                                  _accentHex = draftAccentHex;
                                                });
                                              }
                                              if (sheetCtx.mounted) Navigator.of(sheetCtx).pop(true);
                                              return;
                                            }
                                          }
                                        }
                                      } catch (_) {}
                                      setSheetState(() => isSaving = false);
                                    },
                              style: ElevatedButton.styleFrom(backgroundColor: accentColor),
                              child: Text(isSaving ? "সেভ হচ্ছে..." : "প্রয়োগ করুন (Apply)"),
                            ),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
              ),
            );
          },
        );
      },
    );

    transformCtrl.dispose();

    if (applied == true && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text("কাস্টম ছবি থিম সেট হয়েছে — পরের বার কিবোর্ড খুললেই দেখাবে"),
          backgroundColor: AppColors.success,
          duration: Duration(seconds: 2),
        ),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final activePreset = KeyboardThemes.getById(_activeThemeId);
    final hasCustomRaw = _bgRawPath != null && File(_bgRawPath!).existsSync();
    final hasCustomBg = _activeThemeId == 'custom_photo' && _bgPath != null && File(_bgPath!).existsSync();

    return Scaffold(
      backgroundColor: AppColors.background,
      appBar: AppBar(
        title: const Text("কিবোর্ড থিম (Theme)"),
        centerTitle: true,
      ),
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              // 1. Key borders global toggle
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
                decoration: BoxDecoration(
                  color: AppColors.surface,
                  borderRadius: BorderRadius.circular(16),
                  border: Border.all(color: AppColors.surfaceLight),
                ),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    const Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            "কি বর্ডার (Key borders)",
                            style: TextStyle(
                              fontSize: 15,
                              fontWeight: FontWeight.bold,
                              color: AppColors.textPrimary,
                            ),
                          ),
                          SizedBox(height: 2),
                          Text(
                            "বাটনে হালকা বর্ডার ও ৩ডি শ্যাডো দেখান",
                            style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                          ),
                        ],
                      ),
                    ),
                    Switch(
                      value: _keyBorders,
                      activeTrackColor: activePreset.accentColor,
                      onChanged: (val) async {
                        await AppConfig.setKbKeyBorders(val);
                        setState(() => _keyBorders = val);
                      },
                    ),
                  ],
                ),
              ),

              const SizedBox(height: 14),

              // 2. Custom Photo Card
              Container(
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(
                  color: AppColors.surface,
                  borderRadius: BorderRadius.circular(16),
                  border: Border.all(
                    color: _activeThemeId == 'custom_photo'
                        ? KeyboardThemes.parseHexColor(_accentHex)
                        : AppColors.surfaceLight,
                    width: _activeThemeId == 'custom_photo' ? 1.8 : 1.0,
                  ),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Container(
                          width: 40,
                          height: 40,
                          decoration: BoxDecoration(
                            color: AppColors.primary.withValues(alpha: 0.16),
                            borderRadius: BorderRadius.circular(10),
                          ),
                          child: const Icon(Icons.photo_library_rounded, color: AppColors.primaryLight),
                        ),
                        const SizedBox(width: 12),
                        const Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                "আমার ছবি (Custom Background)",
                                style: TextStyle(
                                  fontSize: 15,
                                  fontWeight: FontWeight.bold,
                                  color: AppColors.textPrimary,
                                ),
                              ),
                              SizedBox(height: 2),
                              Text(
                                "গ্যালারি থেকে ছবি নিয়ে ক্রপ, ব্রাইটনেস ও ব্লার ঠিক করুন",
                                style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
                              ),
                            ],
                          ),
                        ),
                      ],
                    ),
                    if (hasCustomBg) ...[
                      const SizedBox(height: 12),
                      ClipRRect(
                        borderRadius: BorderRadius.circular(12),
                        child: AspectRatio(
                          aspectRatio: 16 / 9.5,
                          child: Stack(
                            fit: StackFit.expand,
                            children: [
                              Image.file(File(_bgPath!), fit: BoxFit.cover),
                              _KeyboardMiniPreview(
                                preset: KeyboardThemePreset(
                                  id: 'custom_photo',
                                  name: 'Custom Photo',
                                  nameBn: 'কাস্টম ছবি',
                                  backgroundColor: Colors.transparent,
                                  keyColor: const Color(0x88181A22),
                                  keyShadowColor: const Color(0x66000000),
                                  keyBorderColor: const Color(0x40FFFFFF),
                                  keyTextColor: Colors.white,
                                  specialKeyColor: const Color(0xA612141B),
                                  specialKeyTextColor: const Color(0xFFE2E8F0),
                                  accentColor: KeyboardThemes.parseHexColor(_accentHex),
                                  toolbarIconColor: Colors.white,
                                  isLight: false,
                                ),
                                keyBorders: _keyBorders,
                                isPhotoBackground: true,
                              ),
                            ],
                          ),
                        ),
                      ),
                    ],
                    const SizedBox(height: 12),
                    Row(
                      children: [
                        Expanded(
                          child: ElevatedButton.icon(
                            onPressed: _pickAndEditPhoto,
                            icon: const Icon(Icons.add_photo_alternate_rounded, size: 18),
                            label: Text(hasCustomRaw ? "নতুন ছবি বাছুন" : "গ্যালারি থেকে ছবি বাছুন"),
                          ),
                        ),
                        if (hasCustomRaw) ...[
                          const SizedBox(width: 10),
                          OutlinedButton.icon(
                            onPressed: () => _openCustomPhotoEditorSheet(_bgRawPath!),
                            icon: const Icon(Icons.tune_rounded, size: 18),
                            label: const Text("এডিট"),
                          ),
                        ],
                      ],
                    ),
                  ],
                ),
              ),

              const SizedBox(height: 18),
              Row(
                children: [
                  const Text(
                    "নিয়ন / RGB",
                    style: TextStyle(
                      fontSize: 16,
                      fontWeight: FontWeight.bold,
                      color: AppColors.textPrimary,
                    ),
                  ),
                  const SizedBox(width: 8),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                    decoration: BoxDecoration(
                      color: const Color(0x3300E5FF),
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(color: const Color(0xFF00E5FF), width: 0.8),
                    ),
                    child: const Text(
                      "নতুন • LED",
                      style: TextStyle(
                        fontSize: 10.5,
                        fontWeight: FontWeight.bold,
                        color: Color(0xFF38BDF8),
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 4),
              const Text(
                "উজ্জ্বল নিয়ন ও আরজিবি ইফেক্ট — প্রতিটি থিমে আলাদা LED ও ঝিকিমিকি সেটিংস",
                style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
              ),
              const SizedBox(height: 12),
              _buildPresetGrid(KeyboardThemes.neonPresets),

              const SizedBox(height: 22),
              const Text(
                "থিম প্রিসেট (Presets)",
                style: TextStyle(
                  fontSize: 15,
                  fontWeight: FontWeight.bold,
                  color: AppColors.textPrimary,
                ),
              ),
              const SizedBox(height: 4),
              const Text(
                "যেকোনো থিমে ট্যাপ করে প্রিভিউ দেখুন ও প্রয়োগ করুন",
                style: TextStyle(fontSize: 12, color: AppColors.textSecondary),
              ),
              const SizedBox(height: 12),
              _buildPresetGrid(KeyboardThemes.standardPresets),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildPresetGrid(List<KeyboardThemePreset> items) {
    return GridView.builder(
      shrinkWrap: true,
      physics: const NeverScrollableScrollPhysics(),
      itemCount: items.length,
      gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
        crossAxisCount: 2,
        crossAxisSpacing: 12,
        mainAxisSpacing: 12,
        childAspectRatio: 1.08,
      ),
      itemBuilder: (context, index) {
        final preset = items[index];
        final isSelected = _activeThemeId == preset.id;
        final hasPhotoCard =
            preset.neonStyle == NeonThemeStyle.rgbGlowPhoto &&
            _bgPath != null &&
            File(_bgPath!).existsSync();
        return InkWell(
          onTap: () => _openPresetPreviewSheet(preset),
          borderRadius: BorderRadius.circular(14),
          child: Container(
            padding: const EdgeInsets.all(8),
            decoration: BoxDecoration(
              color: AppColors.surface,
              borderRadius: BorderRadius.circular(14),
              border: Border.all(
                color: isSelected ? preset.accentColor : AppColors.surfaceLight,
                width: isSelected ? 2.0 : 1.0,
              ),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Expanded(
                  child: ClipRRect(
                    borderRadius: BorderRadius.circular(10),
                    child: Stack(
                      fit: StackFit.expand,
                      children: [
                        if (hasPhotoCard)
                          Image.file(File(_bgPath!), fit: BoxFit.cover),
                        _KeyboardMiniPreview(
                          preset: preset,
                          keyBorders: preset.isNeon ? true : _keyBorders,
                          isPhotoBackground: hasPhotoCard,
                          compact: true,
                          neonSparkle: preset.neonStyle == NeonThemeStyle.glossyJelly,
                          neonGlowIntensity: _neonGlowIntensity,
                        ),
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 8),
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        preset.nameBn,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          fontSize: 12.5,
                          fontWeight: FontWeight.bold,
                          color: AppColors.textPrimary,
                        ),
                      ),
                    ),
                    if (isSelected)
                      Icon(Icons.check_circle_rounded, size: 16, color: preset.accentColor),
                  ],
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}

class _NeonAnimatedPreviewWrapper extends StatefulWidget {
  final bool animate;
  final Widget Function(double phase) builder;

  const _NeonAnimatedPreviewWrapper({
    required this.animate,
    required this.builder,
  });

  @override
  State<_NeonAnimatedPreviewWrapper> createState() =>
      _NeonAnimatedPreviewWrapperState();
}

class _NeonAnimatedPreviewWrapperState extends State<_NeonAnimatedPreviewWrapper>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;

  @override
  void initState() {
    super.initState();
    _controller = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 6000),
    );
    if (widget.animate) _controller.repeat();
  }

  @override
  void didUpdateWidget(covariant _NeonAnimatedPreviewWrapper oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.animate && !_controller.isAnimating) {
      _controller.repeat();
    } else if (!widget.animate && _controller.isAnimating) {
      _controller.stop();
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (!widget.animate) {
      return widget.builder(0.0);
    }
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, _) => widget.builder(_controller.value),
    );
  }
}

class _NeonSparklePainter extends CustomPainter {
  final double phase;
  final bool starryBackdrop;
  final bool twinkle;

  const _NeonSparklePainter({
    required this.phase,
    required this.starryBackdrop,
    required this.twinkle,
  });

  static const _stars = [
    [0.08, 0.18, 1.3],
    [0.21, 0.42, 1.0],
    [0.37, 0.14, 1.4],
    [0.52, 0.36, 1.1],
    [0.68, 0.22, 1.5],
    [0.83, 0.16, 1.2],
    [0.91, 0.47, 1.3],
    [0.14, 0.72, 1.1],
    [0.44, 0.68, 1.4],
    [0.74, 0.78, 1.2],
    [0.88, 0.85, 1.1],
  ];

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()..style = PaintingStyle.fill;
    for (int i = 0; i < _stars.length; i++) {
      final sx = _stars[i][0] * size.width;
      final sy = _stars[i][1] * size.height;
      final r = _stars[i][2];
      double alpha = starryBackdrop ? 0.45 : 0.25;
      if (twinkle) {
        final wave = 0.5 + 0.5 * math.sin((phase * 2.0 * math.pi) + i * 1.15);
        alpha = 0.20 + 0.75 * wave;
      }
      paint.color = (i % 3 == 0 ? const Color(0xFF93C5FD) : Colors.white)
          .withValues(alpha: alpha);
      canvas.drawCircle(Offset(sx, sy), r, paint);
    }
  }

  @override
  bool shouldRepaint(covariant _NeonSparklePainter oldDelegate) {
    return oldDelegate.phase != phase ||
        oldDelegate.starryBackdrop != starryBackdrop ||
        oldDelegate.twinkle != twinkle;
  }
}

class _KeyboardMiniPreview extends StatelessWidget {
  final KeyboardThemePreset preset;
  final bool keyBorders;
  final bool isPhotoBackground;
  final bool compact;
  final double ledPhase;
  final double sparklePhase;
  final bool neonSparkle;
  final double neonGlowIntensity;

  const _KeyboardMiniPreview({
    required this.preset,
    required this.keyBorders,
    required this.isPhotoBackground,
    this.compact = false,
    this.ledPhase = 0.0,
    this.sparklePhase = 0.0,
    this.neonSparkle = false,
    this.neonGlowIntensity = 0.75,
  });

  BoxDecoration _backgroundDecoration() {
    if (isPhotoBackground) {
      return const BoxDecoration(color: Colors.transparent);
    }
    if (preset.neonStyle == NeonThemeStyle.cyberBlue) {
      return const BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFF050A24),
            Color(0xFF160F38),
            Color(0xFF08203E),
          ],
        ),
      );
    }
    if (preset.neonStyle == NeonThemeStyle.rgbGlowPhoto) {
      return const BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFF1E1B4B),
            Color(0xFF4C1D95),
            Color(0xFF831843),
          ],
        ),
      );
    }
    return BoxDecoration(color: preset.backgroundColor);
  }

  @override
  Widget build(BuildContext context) {
    final radius = compact ? 3.5 : 6.0;
    final gap = compact ? 2.0 : 3.5;
    final showStars = preset.isNeon &&
        (preset.neonStyle == NeonThemeStyle.glossyJelly || neonSparkle);

    return Container(
      decoration: _backgroundDecoration(),
      child: Stack(
        fit: StackFit.expand,
        children: [
          if (showStars)
            CustomPaint(
              painter: _NeonSparklePainter(
                phase: sparklePhase,
                starryBackdrop: preset.neonStyle == NeonThemeStyle.glossyJelly,
                twinkle: neonSparkle,
              ),
            ),
          Padding(
            padding: EdgeInsets.all(compact ? 4 : 6),
            child: Column(
              children: [
                // Top toolbar
                SizedBox(
                  height: compact ? 14 : 26,
                  child: Row(
                    children: [
                      if (!compact) ...[
                        Icon(Icons.apps_rounded, size: 13, color: preset.toolbarIconColor),
                        const SizedBox(width: 8),
                        Icon(Icons.settings_rounded, size: 13, color: preset.toolbarIconColor),
                        const SizedBox(width: 8),
                        Icon(Icons.content_paste_rounded, size: 13, color: preset.toolbarIconColor),
                        const SizedBox(width: 8),
                        Container(
                          padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                          decoration: BoxDecoration(
                            color: keyBorders ? preset.specialKeyColor : Colors.transparent,
                            borderRadius: BorderRadius.circular(10),
                            border: Border.all(
                              color: keyBorders ? preset.keyBorderColor : preset.accentColor,
                              width: 0.8,
                            ),
                          ),
                          child: Text(
                            "✨ বাংলা",
                            style: TextStyle(
                              fontSize: 8.5,
                              fontWeight: FontWeight.bold,
                              color: preset.accentColor,
                            ),
                          ),
                        ),
                      ],
                      const Spacer(),
                      Container(
                        width: compact ? 12 : 22,
                        height: compact ? 12 : 22,
                        decoration: BoxDecoration(
                          color: preset.accentColor,
                          shape: BoxShape.circle,
                        ),
                        child: Icon(Icons.mic_rounded, size: compact ? 8 : 13, color: Colors.white),
                      ),
                    ],
                  ),
                ),
                SizedBox(height: gap),
                // Number row
                if (!compact)
                  Expanded(
                    child: _buildKeyRow(
                      const ['১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯', '০'],
                      rowIndex: 0,
                      radius: radius,
                      gap: gap,
                    ),
                  ),
                if (!compact) SizedBox(height: gap),
                // QWERTY rows
                Expanded(
                  child: _buildKeyRow(
                    const ['q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p'],
                    rowIndex: 1,
                    radius: radius,
                    gap: gap,
                  ),
                ),
                SizedBox(height: gap),
                Expanded(
                  child: Padding(
                    padding: EdgeInsets.symmetric(horizontal: compact ? 5 : 10),
                    child: _buildKeyRow(
                      const ['a', 's', 'd', 'f', 'g', 'h', 'j', 'k', 'l'],
                      rowIndex: 2,
                      radius: radius,
                      gap: gap,
                    ),
                  ),
                ),
                SizedBox(height: gap),
                Expanded(
                  child: Row(
                    children: [
                      _specialKeyBox(
                        flex: 15,
                        colFraction: 0.05,
                        rowIndex: 3,
                        radius: radius,
                        childBuilder: (fg) => Icon(Icons.arrow_upward_rounded, size: compact ? 8 : 13, color: fg),
                      ),
                      SizedBox(width: gap),
                      for (int i = 0; i < 7; i++)
                        Expanded(
                          flex: 10,
                          child: Padding(
                            padding: EdgeInsets.only(right: gap),
                            child: _letterKeyBox(
                              const ['z', 'x', 'c', 'v', 'b', 'n', 'm'][i],
                              radius,
                              colFraction: (i + 1.5) / 9.0,
                              rowIndex: 3,
                            ),
                          ),
                        ),
                      _specialKeyBox(
                        flex: 15,
                        colFraction: 0.94,
                        rowIndex: 3,
                        radius: radius,
                        childBuilder: (fg) => Icon(Icons.backspace_outlined, size: compact ? 8 : 12, color: fg),
                      ),
                    ],
                  ),
                ),
                SizedBox(height: gap),
                // Bottom row
                Expanded(
                  child: Row(
                    children: [
                      _specialKeyBox(
                        flex: 12,
                        colFraction: 0.05,
                        rowIndex: 4,
                        radius: radius,
                        childBuilder: (fg) => Text(
                          "?123",
                          style: TextStyle(fontSize: compact ? 6 : 9, fontWeight: FontWeight.bold, color: fg),
                        ),
                      ),
                      SizedBox(width: gap),
                      _specialKeyBox(
                        flex: 10,
                        colFraction: 0.16,
                        rowIndex: 4,
                        radius: radius,
                        childBuilder: (fg) => Text(
                          "বাং",
                          style: TextStyle(fontSize: compact ? 6 : 9, fontWeight: FontWeight.bold, color: fg),
                        ),
                      ),
                      SizedBox(width: gap),
                      _specialKeyBox(
                        flex: 9,
                        colFraction: 0.30,
                        rowIndex: 4,
                        radius: radius,
                        childBuilder: (fg) => Icon(Icons.emoji_emotions_outlined, size: compact ? 7 : 12, color: fg),
                      ),
                      SizedBox(width: gap),
                      Expanded(
                        flex: 36,
                        child: _buildSpaceBar(radius),
                      ),
                      SizedBox(width: gap),
                      _specialKeyBox(
                        flex: 9,
                        colFraction: 0.78,
                        rowIndex: 4,
                        radius: radius,
                        childBuilder: (fg) => Text(
                          "।",
                          style: TextStyle(fontSize: compact ? 7 : 11, fontWeight: FontWeight.bold, color: fg),
                        ),
                      ),
                      SizedBox(width: gap),
                      Expanded(
                        flex: 15,
                        child: _buildEnterKey(),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildKeyRow(
    List<String> keys, {
    required int rowIndex,
    required double radius,
    required double gap,
  }) {
    final denom = keys.length > 1 ? (keys.length - 1).toDouble() : 1.0;
    return Row(
      children: [
        for (int i = 0; i < keys.length; i++)
          Expanded(
            child: Padding(
              padding: EdgeInsets.only(right: i < keys.length - 1 ? gap : 0),
              child: _letterKeyBox(
                keys[i],
                radius,
                colFraction: i / denom,
                rowIndex: rowIndex,
              ),
            ),
          ),
      ],
    );
  }

  BoxDecoration _neonKeyDecoration({
    required double colFraction,
    required int rowIndex,
    required double radius,
    bool isSpecial = false,
  }) {
    final primary = KeyboardThemes.neonColorAt(preset.neonStyle, colFraction, rowIndex, ledPhase);
    final blur = (compact ? 2.5 : 5.0) * neonGlowIntensity;
    final glowAlpha = (0.35 + 0.45 * neonGlowIntensity).clamp(0.2, 0.85);

    switch (preset.neonStyle) {
      case NeonThemeStyle.neonOutline:
      case NeonThemeStyle.neonPinkBlue:
        return BoxDecoration(
          color: isSpecial ? const Color(0x330F172A) : const Color(0x16000000),
          borderRadius: BorderRadius.circular(radius),
          border: Border.all(
            color: Color.lerp(primary, Colors.white, 0.16)!,
            width: compact ? 0.9 : 1.5,
          ),
          boxShadow: [
            BoxShadow(
              color: primary.withValues(alpha: glowAlpha),
              blurRadius: blur,
              spreadRadius: compact ? 0.2 : 0.6,
            ),
          ],
        );
      case NeonThemeStyle.glossyJelly:
        final top = Color.lerp(primary, Colors.white, isSpecial ? 0.08 : 0.25)!;
        final bot = Color.lerp(primary, Colors.black, isSpecial ? 0.42 : 0.28)!;
        return BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [top, bot],
          ),
          borderRadius: BorderRadius.circular(radius + 1.5),
          border: Border.all(color: Colors.white54, width: compact ? 0.6 : 1.0),
          boxShadow: [
            BoxShadow(
              color: primary.withValues(alpha: glowAlpha * 0.85),
              blurRadius: blur,
            ),
          ],
        );
      case NeonThemeStyle.rgbGlow:
        return BoxDecoration(
          color: isSpecial ? const Color(0xFF0E1018) : const Color(0xFF07080D),
          borderRadius: BorderRadius.circular(radius),
          border: Border.all(
            color: primary.withValues(alpha: 0.72),
            width: compact ? 0.7 : 1.1,
          ),
          boxShadow: [
            BoxShadow(
              color: primary.withValues(alpha: glowAlpha),
              blurRadius: blur * 1.2,
              spreadRadius: compact ? 0.4 : 0.9,
            ),
          ],
        );
      case NeonThemeStyle.rgbGlowPhoto:
        return BoxDecoration(
          color: isSpecial ? const Color(0xD00D101B) : const Color(0xC8080A12),
          borderRadius: BorderRadius.circular(radius),
          border: Border.all(
            color: primary.withValues(alpha: 0.78),
            width: compact ? 0.7 : 1.1,
          ),
          boxShadow: [
            BoxShadow(
              color: primary.withValues(alpha: glowAlpha),
              blurRadius: blur * 1.2,
              spreadRadius: compact ? 0.3 : 0.8,
            ),
          ],
        );
      case NeonThemeStyle.cyberBlue:
        return BoxDecoration(
          color: isSpecial ? const Color(0x660F2859) : const Color(0x400A1D42),
          borderRadius: BorderRadius.circular(radius),
          border: Border.all(
            color: primary,
            width: compact ? 0.8 : 1.4,
          ),
          boxShadow: [
            BoxShadow(
              color: const Color(0xFF00F0FF).withValues(alpha: glowAlpha * 0.9),
              blurRadius: blur,
            ),
          ],
        );
      case NeonThemeStyle.none:
        return const BoxDecoration();
    }
  }

  Color _neonForeground({
    required double colFraction,
    required int rowIndex,
    bool isSpecial = false,
  }) {
    if (preset.neonStyle == NeonThemeStyle.glossyJelly) {
      return Colors.white;
    }
    if (preset.neonStyle == NeonThemeStyle.cyberBlue) {
      return isSpecial ? const Color(0xFF7DD3FC) : const Color(0xFFE0FCFF);
    }
    final primary = KeyboardThemes.neonColorAt(preset.neonStyle, colFraction, rowIndex, ledPhase);
    return Color.lerp(primary, Colors.white, isSpecial ? 0.45 : 0.25)!;
  }

  Widget _buildSpaceBar(double radius) {
    if (preset.isNeon) {
      final primary = KeyboardThemes.neonColorAt(preset.neonStyle, 0.5, 4, ledPhase);
      return Container(
        decoration: _neonKeyDecoration(colFraction: 0.5, rowIndex: 4, radius: radius),
        alignment: Alignment.center,
        child: Text(
          "Ayyzan",
          style: TextStyle(
            fontSize: compact ? 6.5 : 9.5,
            fontWeight: FontWeight.w600,
            color: (preset.neonStyle == NeonThemeStyle.glossyJelly
                    ? Colors.white
                    : Color.lerp(primary, Colors.white, 0.35)!)
                .withValues(alpha: 0.9),
          ),
        ),
      );
    }
    return Container(
      decoration: BoxDecoration(
        color: keyBorders
            ? preset.keyColor
            : (isPhotoBackground
                ? const Color(0x66181A22)
                : (preset.isLight ? const Color(0x1F000000) : const Color(0x26FFFFFF))),
        borderRadius: BorderRadius.circular(radius),
        border: keyBorders ? Border.all(color: preset.keyBorderColor, width: 0.6) : null,
      ),
      alignment: Alignment.center,
      child: Text(
        "Ayyzan",
        style: TextStyle(
          fontSize: compact ? 6.5 : 9.5,
          color: preset.keyTextColor.withValues(alpha: 0.75),
        ),
      ),
    );
  }

  Widget _buildEnterKey() {
    if (preset.isNeon) {
      final primary = KeyboardThemes.neonColorAt(preset.neonStyle, 0.94, 4, ledPhase);
      return Container(
        decoration: BoxDecoration(
          color: primary,
          borderRadius: BorderRadius.circular(20),
          boxShadow: [
            BoxShadow(
              color: primary.withValues(alpha: (0.4 + 0.45 * neonGlowIntensity).clamp(0.2, 0.9)),
              blurRadius: (compact ? 2.5 : 5.0) * neonGlowIntensity,
            ),
          ],
        ),
        alignment: Alignment.center,
        child: Icon(Icons.keyboard_return_rounded, size: compact ? 8 : 13, color: Colors.white),
      );
    }
    return Container(
      decoration: BoxDecoration(
        color: preset.accentColor,
        borderRadius: BorderRadius.circular(20),
      ),
      alignment: Alignment.center,
      child: Icon(Icons.keyboard_return_rounded, size: compact ? 8 : 13, color: Colors.white),
    );
  }

  Widget _letterKeyBox(
    String label,
    double radius, {
    required double colFraction,
    required int rowIndex,
  }) {
    if (preset.isNeon) {
      final fg = _neonForeground(colFraction: colFraction, rowIndex: rowIndex);
      return Container(
        decoration: _neonKeyDecoration(colFraction: colFraction, rowIndex: rowIndex, radius: radius),
        child: Stack(
          alignment: Alignment.center,
          children: [
            if (preset.neonStyle == NeonThemeStyle.glossyJelly && !compact) ...[
              Positioned(
                top: 1.5,
                left: 3,
                right: 3,
                height: 4,
                child: Container(
                  decoration: BoxDecoration(
                    color: Colors.white.withValues(alpha: 0.38),
                    borderRadius: BorderRadius.circular(3),
                  ),
                ),
              ),
              Positioned(
                bottom: 2,
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: const [
                    CircleAvatar(radius: 0.9, backgroundColor: Colors.white70),
                    SizedBox(width: 2.5),
                    CircleAvatar(radius: 1.1, backgroundColor: Colors.white),
                    SizedBox(width: 2.5),
                    CircleAvatar(radius: 0.9, backgroundColor: Colors.white70),
                  ],
                ),
              ),
            ],
            Text(
              label,
              style: TextStyle(
                fontSize: compact ? 7.5 : 11.5,
                fontWeight: FontWeight.w600,
                color: fg,
              ),
            ),
          ],
        ),
      );
    }
    final bg = keyBorders
        ? preset.keyColor
        : (isPhotoBackground ? const Color(0x38000000) : Colors.transparent);
    return Container(
      decoration: BoxDecoration(
        color: bg,
        borderRadius: BorderRadius.circular(radius),
        border: keyBorders ? Border.all(color: preset.keyBorderColor, width: 0.6) : null,
        boxShadow: keyBorders
            ? [
                BoxShadow(
                  color: preset.keyShadowColor,
                  offset: Offset(0, compact ? 0.8 : 1.5),
                  blurRadius: 0,
                ),
              ]
            : null,
      ),
      alignment: Alignment.center,
      child: Text(
        label,
        style: TextStyle(
          fontSize: compact ? 7.5 : 11.5,
          fontWeight: FontWeight.w500,
          color: preset.keyTextColor,
        ),
      ),
    );
  }

  Widget _specialKeyBox({
    required int flex,
    required double colFraction,
    required int rowIndex,
    required double radius,
    required Widget Function(Color foregroundColor) childBuilder,
  }) {
    if (preset.isNeon) {
      final fg = _neonForeground(colFraction: colFraction, rowIndex: rowIndex, isSpecial: true);
      return Expanded(
        flex: flex,
        child: Container(
          decoration: _neonKeyDecoration(
            colFraction: colFraction,
            rowIndex: rowIndex,
            radius: radius,
            isSpecial: true,
          ),
          alignment: Alignment.center,
          child: childBuilder(fg),
        ),
      );
    }
    final bg = keyBorders
        ? preset.specialKeyColor
        : (isPhotoBackground ? const Color(0x38000000) : Colors.transparent);
    return Expanded(
      flex: flex,
      child: Container(
        decoration: BoxDecoration(
          color: bg,
          borderRadius: BorderRadius.circular(radius),
          border: keyBorders ? Border.all(color: preset.keyBorderColor, width: 0.6) : null,
        ),
        alignment: Alignment.center,
        child: childBuilder(preset.specialKeyTextColor),
      ),
    );
  }
}
