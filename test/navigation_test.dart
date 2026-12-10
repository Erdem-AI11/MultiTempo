import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:multitempo/app/multitempo_app.dart';

void main() {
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
