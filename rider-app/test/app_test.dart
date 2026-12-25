import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:provider/provider.dart';
import 'package:rider_app/app/app.dart';
import 'package:rider_app/core/config/server_config.dart';
import 'package:rider_app/core/localization/app_localizations.dart';
import 'package:rider_app/core/localization/locale_controller.dart';
import 'package:rider_app/core/network/api_client.dart';
import 'package:rider_app/core/storage/key_value_store.dart';
import 'package:rider_app/core/storage/token_storage.dart';
import 'package:rider_app/features/assignments/domain/delivery_assignment.dart';
import 'package:rider_app/features/auth/data/auth_api.dart';
import 'package:rider_app/features/auth/state/auth_controller.dart';
import 'package:rider_app/features/availability/domain/rider_status.dart';
import 'package:rider_app/features/profile/presentation/profile_screen.dart';

/// Builds a fully in-memory auth graph so widget tests never touch plugin
/// channels (secure storage / shared_preferences) or the network.
({AuthController auth, ServerConfig config, ApiClient apiClient,
      LocaleController localeController, InMemoryKeyValueStore store})
    buildTestGraph() {
  final InMemoryKeyValueStore store = InMemoryKeyValueStore();
  final ServerConfig config = ServerConfig(InMemoryKeyValueStore());
  final ApiClient apiClient = ApiClient(serverConfig: config);
  final AuthController auth = AuthController(
    authApi: AuthApi(config),
    apiClient: apiClient,
    tokenStorage: InMemoryTokenStorage(),
    allowedRole: 'RIDER',
    pendingAllowed: true,
  );
  auth.attach();
  return (
    auth: auth,
    config: config,
    apiClient: apiClient,
    localeController: LocaleController(store),
    store: store,
  );
}

void main() {
  testWidgets('RiderApp shows the login screen when signed out',
      (WidgetTester tester) async {
    final graph = buildTestGraph();
    await graph.auth.bootstrap(); // empty storage -> unauthenticated

    await tester.pumpWidget(
      RiderApp(
        auth: graph.auth,
        serverConfig: graph.config,
        apiClient: graph.apiClient,
        localeController: graph.localeController,
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('বিডি কুইকমার্ট রাইডার'), findsOneWidget);
    expect(find.byType(TextFormField), findsNWidgets(2));
    expect(find.text('Change server URL'), findsOneWidget);
  });

  test('Localizations resolve rider-specific vocabulary', () {
    final AppLocalizations bangla = AppLocalizations(const Locale('bn'));
    final AppLocalizations english = AppLocalizations(const Locale('en'));

    expect(bangla.isBangla, isTrue);
    expect(bangla.navAssignments, 'অ্যাসাইনমেন্ট');
    expect(english.navAssignments, 'Assignments');
    expect(english.accept, 'Accept');
  });

  test('A stale location fix is not treated as live', () {
    final RiderLocation fresh = RiderLocation(
      latitude: 23.7,
      longitude: 90.4,
      recordedAt: DateTime.now(),
    );
    final RiderLocation stale = RiderLocation(
      latitude: 23.7,
      longitude: 90.4,
      recordedAt: DateTime.now().subtract(const Duration(minutes: 5)),
    );

    expect(fresh.isFresh(), isTrue);
    expect(stale.isFresh(), isFalse);
  });

  test('Assignment starts in the offered state', () {
    const DeliveryAssignment assignment = DeliveryAssignment(
      id: 'a1',
      orderId: 'o1',
      storeName: 'Mirpur Dark Store',
      pickupAddress: 'Mirpur 10',
      dropOffAddress: 'Kazipara',
      estimatedDistanceKm: 3.4,
      estimatedEtaMinutes: 18,
      estimatedPayAmount: 45,
      pickupLatitude: 23.78,
      pickupLongitude: 90.36,
      dropOffLatitude: 23.79,
      dropOffLongitude: 90.38,
    );

    expect(assignment.status, AssignmentStatus.offered);
    expect(assignment.isActive, isFalse);
    expect(assignment.copyWith(status: AssignmentStatus.accepted).isActive,
        isTrue);
  });

  test('LocaleController persists language choice and restores it', () async {
    final InMemoryKeyValueStore store = InMemoryKeyValueStore();
    final LocaleController first = LocaleController(store);
    await first.load();
    expect(first.locale.languageCode, 'bn');

    await first.setLanguageCode('en');
    expect(first.locale.languageCode, 'en');
    expect(await store.read(LocaleController.storageKey), 'en');

    final LocaleController second = LocaleController(store);
    await second.load();
    expect(second.locale.languageCode, 'en');
  });

  testWidgets('Rider ProfileScreen language radio switches locale and persists it',
      (WidgetTester tester) async {
    final graph = buildTestGraph();
    await graph.auth.bootstrap();
    final LocaleController locale = LocaleController(graph.store);
    await locale.load();

    await tester.pumpWidget(
      ChangeNotifierProvider<LocaleController>.value(
        value: locale,
        child: ChangeNotifierProvider<AuthController>.value(
          value: graph.auth,
          child: ListenableBuilder(
            listenable: locale,
            builder: (BuildContext context, Widget? _) => MaterialApp(
              locale: locale.locale,
              supportedLocales: AppLocalizations.supportedLocales,
              localizationsDelegates: const [
                AppLocalizations.delegate,
                GlobalMaterialLocalizations.delegate,
                GlobalWidgetsLocalizations.delegate,
                GlobalCupertinoLocalizations.delegate,
              ],
              home: const ProfileScreen(),
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('ভাষা'), findsOneWidget);
    await tester.tap(find.text('English'));
    await tester.pumpAndSettle();

    expect(locale.locale.languageCode, 'en');
    expect(await graph.store.read(LocaleController.storageKey), 'en');
    expect(find.text('Language'), findsOneWidget);
  });
}
