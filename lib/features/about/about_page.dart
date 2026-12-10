import 'package:material_ui/material_ui.dart';
import '../../core/ui/page_body.dart';

class AboutPage extends StatelessWidget {
  const AboutPage({super.key});

  @override
  Widget build(BuildContext context) {
    final type = Theme.of(context).textTheme;
    return Scaffold(
      appBar: AppBar(title: const Text('Uygulama hakkında')),
      body: PageBody(children: [
        Text('MultiTempo', style: type.headlineLarge),
        const SizedBox(height: 12),
        Text('Kendi müzik arşivin için geliştirilen çevrimdışı Android oynatıcı.',
          style: type.bodyLarge),
        const SizedBox(height: 22),
        const Text('Geliştirme sürümü · 1.0.0-rc.1'),
      ]),
    );
  }
}
