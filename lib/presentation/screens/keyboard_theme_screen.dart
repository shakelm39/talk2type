import 'dart:io';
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
    });
  }

  Future<void> _openPresetPreviewSheet(KeyboardThemePreset preset) async {
    bool draftBorders = _keyBorders;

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
            return SafeArea(
              child: SingleChildScrollView(
                padding: const EdgeInsets.fromLTRB(16, 14, 16, 18),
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
                    const SizedBox(height: 12),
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
                    const SizedBox(height: 14),
                    ClipRRect(
                      borderRadius: BorderRadius.circular(14),
                      child: AspectRatio(
                        aspectRatio: 16 / 10.5,
                        child: _KeyboardMiniPreview(
                          preset: preset,
                          keyBorders: draftBorders,
                          isPhotoBackground: false,
                        ),
                      ),
                    ),
                    const SizedBox(height: 12),
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
                      decoration: BoxDecoration(
                        color: AppColors.background,
                        borderRadius: BorderRadius.circular(12),
                        border: Border.all(color: AppColors.surfaceLight),
                      ),
                      child: Row(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          const Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                "কি বর্ডার (Key borders)",
                                style: TextStyle(
                                  fontSize: 14,
                                  fontWeight: FontWeight.w600,
                                  color: AppColors.textPrimary,
                                ),
                              ),
                              Text(
                                "প্রতিটি বাটনের চারপাশে বর্ডার ও শ্যাডো",
                                style: TextStyle(fontSize: 11.5, color: AppColors.textSecondary),
                              ),
                            ],
                          ),
                          Switch(
                            value: draftBorders,
                            activeTrackColor: preset.accentColor,
                            onChanged: (v) => setSheetState(() => draftBorders = v),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(height: 16),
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
            );
          },
        );
      },
    );

    if (applied == true) {
      await AppConfig.saveKbTheme(
        themeId: preset.id,
        keyBorders: draftBorders,
      );
      if (!mounted) return;
      setState(() {
        _activeThemeId = preset.id;
        _keyBorders = draftBorders;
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

              GridView.builder(
                shrinkWrap: true,
                physics: const NeverScrollableScrollPhysics(),
                itemCount: KeyboardThemes.presets.length,
                gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
                  crossAxisCount: 2,
                  crossAxisSpacing: 12,
                  mainAxisSpacing: 12,
                  childAspectRatio: 1.08,
                ),
                itemBuilder: (context, index) {
                  final preset = KeyboardThemes.presets[index];
                  final isSelected = _activeThemeId == preset.id;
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
                              child: _KeyboardMiniPreview(
                                preset: preset,
                                keyBorders: _keyBorders,
                                isPhotoBackground: false,
                                compact: true,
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
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _KeyboardMiniPreview extends StatelessWidget {
  final KeyboardThemePreset preset;
  final bool keyBorders;
  final bool isPhotoBackground;
  final bool compact;

  const _KeyboardMiniPreview({
    required this.preset,
    required this.keyBorders,
    required this.isPhotoBackground,
    this.compact = false,
  });

  @override
  Widget build(BuildContext context) {
    final radius = compact ? 3.5 : 6.0;
    final gap = compact ? 2.0 : 3.5;

    return Container(
      color: isPhotoBackground ? Colors.transparent : preset.backgroundColor,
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
                radius: radius,
                gap: gap,
              ),
            ),
          if (!compact) SizedBox(height: gap),
          // QWERTY rows
          Expanded(
            child: _buildKeyRow(
              const ['q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p'],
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
                  radius: radius,
                  child: Icon(Icons.arrow_upward_rounded, size: compact ? 8 : 13, color: preset.specialKeyTextColor),
                ),
                SizedBox(width: gap),
                ...['z', 'x', 'c', 'v', 'b', 'n', 'm'].map(
                  (c) => Expanded(
                    flex: 10,
                    child: Padding(
                      padding: EdgeInsets.only(right: gap),
                      child: _letterKeyBox(c, radius),
                    ),
                  ),
                ),
                _specialKeyBox(
                  flex: 15,
                  radius: radius,
                  child: Icon(Icons.backspace_outlined, size: compact ? 8 : 12, color: preset.specialKeyTextColor),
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
                  radius: radius,
                  child: Text(
                    "?123",
                    style: TextStyle(fontSize: compact ? 6 : 9, fontWeight: FontWeight.bold, color: preset.specialKeyTextColor),
                  ),
                ),
                SizedBox(width: gap),
                _specialKeyBox(
                  flex: 10,
                  radius: radius,
                  child: Text(
                    "বাং",
                    style: TextStyle(fontSize: compact ? 6 : 9, fontWeight: FontWeight.bold, color: preset.specialKeyTextColor),
                  ),
                ),
                SizedBox(width: gap),
                _specialKeyBox(
                  flex: 9,
                  radius: radius,
                  child: Icon(Icons.emoji_emotions_outlined, size: compact ? 7 : 12, color: preset.specialKeyTextColor),
                ),
                SizedBox(width: gap),
                Expanded(
                  flex: 36,
                  child: Container(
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
                  ),
                ),
                SizedBox(width: gap),
                _specialKeyBox(
                  flex: 9,
                  radius: radius,
                  child: Text(
                    "।",
                    style: TextStyle(fontSize: compact ? 7 : 11, fontWeight: FontWeight.bold, color: preset.specialKeyTextColor),
                  ),
                ),
                SizedBox(width: gap),
                Expanded(
                  flex: 15,
                  child: Container(
                    decoration: BoxDecoration(
                      color: preset.accentColor,
                      borderRadius: BorderRadius.circular(20),
                    ),
                    alignment: Alignment.center,
                    child: Icon(Icons.keyboard_return_rounded, size: compact ? 8 : 13, color: Colors.white),
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildKeyRow(List<String> keys, {required double radius, required double gap}) {
    return Row(
      children: [
        for (int i = 0; i < keys.length; i++)
          Expanded(
            child: Padding(
              padding: EdgeInsets.only(right: i < keys.length - 1 ? gap : 0),
              child: _letterKeyBox(keys[i], radius),
            ),
          ),
      ],
    );
  }

  Widget _letterKeyBox(String label, double radius) {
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

  Widget _specialKeyBox({required int flex, required double radius, required Widget child}) {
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
        child: child,
      ),
    );
  }
}
