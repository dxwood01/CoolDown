import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:cooldown/main.dart';

void main() {
  testWidgets('shows Cool Down and follows the system theme', (
    WidgetTester tester,
  ) async {
    await tester.pumpWidget(const CoolDownApp());

    expect(find.text('Cool Down'), findsOneWidget);
    final app = tester.widget<MaterialApp>(find.byType(MaterialApp));
    expect(app.themeMode, ThemeMode.system);
  });
}
