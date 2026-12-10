import 'package:material_ui/material_ui.dart';
import '../features/library/library_page.dart';
import '../features/about/about_page.dart';

Future<void> openLibrary(BuildContext context) => Navigator.of(context).push<void>(
  MaterialPageRoute<void>(builder: (_) => const LibraryPage()),
);

Future<void> openAbout(BuildContext context) => Navigator.of(context).push<void>(
  MaterialPageRoute<void>(builder: (_) => const AboutPage()),
);
