import 'package:material_ui/material_ui.dart';

const amber = Color(0xFFF4BD73);
const canvasColor = Color(0xFF101111);
const panelColor = Color(0xFF202222);

ThemeData buildTheme() {
  final scheme = ColorScheme.fromSeed(
    seedColor: amber,
    brightness: Brightness.dark,
  ).copyWith(primary: amber, surface: canvasColor, onSurface: const Color(0xFFF5F2ED));
  final base = ThemeData(useMaterial3: true, colorScheme: scheme, fontFamily: 'Roboto');
  return base.copyWith(
    scaffoldBackgroundColor: canvasColor,
    appBarTheme: const AppBarTheme(backgroundColor: canvasColor, centerTitle: false),
    textTheme: base.textTheme.copyWith(
      headlineLarge: const TextStyle(fontSize: 36, height: 1.12, fontWeight: FontWeight.w700, letterSpacing: -1.2),
      titleLarge: const TextStyle(fontSize: 22, fontWeight: FontWeight.w600),
      bodyLarge: const TextStyle(fontSize: 16, height: 1.5, color: Color(0xFFCCCAC4)),
    ),
    filledButtonTheme: FilledButtonThemeData(style: FilledButton.styleFrom(
      minimumSize: const Size(48, 50),
      padding: const EdgeInsets.symmetric(horizontal: 22, vertical: 12),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
    )),
  );
}
