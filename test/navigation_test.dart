import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:multitempo/app/multitempo_app.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const library = MethodChannel('multitempo/library');
  final messenger = TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
  Map<String, dynamic>? report;
  final rows = <Map<String, dynamic>>[];
  setUp(() {
    rows.clear();
    report = null;
    messenger.setMockMethodCallHandler(library, (call) async {
      switch (call.method) {
        case 'collections':
          return {'lists': <String, String>{}, 'sort': 'title'};
        case 'list':
          return rows;
        case 'folder':
        case 'files':
        case 'singleFile':
          return report;
        default:
          throw MissingPluginException(call.method);
      }
    });
  });
  tearDown(() => messenger.setMockMethodCallHandler(library, null));

  Future<void> openLibrary(WidgetTester tester) async {
    await tester.pumpWidget(const MultiTempoApp());
    await tester.pumpAndSettle();
    await tester.tap(find.text('Kütüphaneyi aç'));
    await tester.pumpAndSettle();
  }

  testWidgets('Kısmi tarama şarkıyı korur ve erişim hatasını gösterir', (tester) async {
    await openLibrary(tester);
    await tester.enterText(find.byType(TextField), 'başka');
    await tester.pump(const Duration(milliseconds: 250));
    await tester.pumpAndSettle();
    report = {'songs': 1, 'title': 'Demo', 'failures': 1, 'warning': 'Okuma izni yok.'};
    rows.add({'id': 'one', 'title': 'Demo', 'uri': 'content://demo/one'});
    await tester.tap(find.text('Klasör seç'));
    await tester.pumpAndSettle();
    expect(find.text('Demo'), findsOneWidget);
    expect(find.textContaining('Okuma izni yok.'), findsOneWidget);
    expect(find.text('başka'), findsNothing);
  });

  testWidgets('İptal ve boş klasör farklı sonuç verir', (tester) async {
    await openLibrary(tester);
    await tester.tap(find.text('Klasör seç'));
    await tester.pumpAndSettle();
    expect(find.textContaining('ses dosyası bulunamadı'), findsNothing);
    report = {'songs': 0, 'failures': 0};
    await tester.tap(find.text('Klasör seç'));
    await tester.pumpAndSettle();
    expect(find.textContaining('ses dosyası bulunamadı'), findsOneWidget);
  });

  testWidgets('Tek dosya ve çoklu seçim tarama sonucunu gösterir', (tester) async {
    await openLibrary(tester);
    report = {'songs': 1, 'title': 'Solo', 'failures': 0};
    await tester.tap(find.text('Tek şarkı ekle'));
    await tester.pumpAndSettle();
    expect(find.text('Kütüphanede · Solo'), findsOneWidget);
    report = {'songs': 2, 'failures': 0, 'temporary': true};
    await tester.tap(find.text('Birden fazla seç'));
    await tester.pumpAndSettle();
    expect(find.textContaining('2 şarkı tarandı.'), findsOneWidget);
    expect(find.textContaining('Erişim geçici'), findsOneWidget);
  });
  testWidgets('Ana sayfadan kütüphaneye ve hakkında ekranına gidilir', (tester) async {
    await tester.pumpWidget(const MultiTempoApp());
    await tester.pumpAndSettle();
    await tester.tap(find.text('Kütüphaneyi aç'));
    await tester.pumpAndSettle();
    expect(find.text('Henüz şarkı yok'), findsOneWidget);
    await tester.tap(find.byType(BackButton));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('Uygulama hakkında'));
    await tester.pumpAndSettle();
    expect(find.text('Geliştirme sürümü · 1.0.0-rc.1'), findsOneWidget);
    await tester.tap(find.byType(BackButton));
    await tester.pumpAndSettle();
    expect(find.text('Müzik arşivin'), findsOneWidget);
  });

  testWidgets('Dar ekran ve büyük metinde ana eylem erişilebilir', (tester) async {
    tester.view.physicalSize = const Size(320, 568);
    tester.view.devicePixelRatio = 1;
    tester.platformDispatcher.textScaleFactorTestValue = 2;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await tester.pumpWidget(const MultiTempoApp());
    await tester.pumpAndSettle();
    final action = find.text('Kütüphaneyi aç');
    await tester.scrollUntilVisible(action.hitTestable(), 120, scrollable: find.byType(Scrollable));
    await tester.pumpAndSettle();
    await tester.tap(action.hitTestable());
    await tester.pumpAndSettle();
    expect(find.text('Henüz şarkı yok'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
