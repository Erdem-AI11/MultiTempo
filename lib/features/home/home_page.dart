import 'package:material_ui/material_ui.dart';
import '../../app/navigation.dart';
import '../../core/ui/action_button.dart';
import '../../core/ui/page_body.dart';
import 'record_art.dart';

class HomePage extends StatelessWidget {
  const HomePage({super.key});

  @override
  Widget build(BuildContext context) {
    final type = Theme.of(context).textTheme;
    return Scaffold(
      appBar: AppBar(title: Row(children: [
        ClipRRect(
          borderRadius: BorderRadius.circular(8),
          child: Image.asset('assets/brand/multitempo.jpg', width: 40,
              height: 40, excludeFromSemantics: true),
        ),
        const SizedBox(width: 10),
        const Flexible(child: Text('MultiTempo')),
      ]), actions: [
        IconButton(tooltip: 'Uygulama hakkında', icon: const Icon(Icons.info_outline),
          onPressed: () => openAbout(context)),
      ]),
      body: PageBody(children: [
        const RecordArt(),
        const SizedBox(height: 28),
        Text('Müzik arşivin', style: type.headlineLarge),
        const SizedBox(height: 10),
        Text('Şarkılarını kütüphanede keşfet.', style: type.bodyLarge),
        const SizedBox(height: 24),
        ActionButton(label: 'Kütüphaneyi aç', onPressed: () => openLibrary(context)),
      ]),
    );
  }
}
