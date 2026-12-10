import 'package:material_ui/material_ui.dart';
import '../features/home/home_page.dart';
import 'theme.dart';
import '../features/player/mini_player.dart';

class MultiTempoApp extends StatelessWidget {
  const MultiTempoApp({super.key});

  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'MultiTempo',
    debugShowCheckedModeBanner: false,
    locale: const Locale('tr'),
    supportedLocales: const [Locale('tr')],
    localizationsDelegates: GlobalMaterialLocalizations.delegates,
    theme: buildTheme(),
    builder: (context, child) => MiniPlayerLayout(child: child!),
    home: const HomePage(),
  );
}
