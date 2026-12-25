import 'package:customer_app/app/app.dart';
import 'package:customer_app/core/config/server_config.dart';
import 'package:customer_app/core/localization/app_localizations.dart';
import 'package:customer_app/core/localization/locale_controller.dart';
import 'package:customer_app/core/network/api_client.dart';
import 'package:customer_app/core/storage/key_value_store.dart';
import 'package:customer_app/core/storage/token_storage.dart';
import 'package:customer_app/features/auth/data/auth_api.dart';
import 'package:customer_app/features/auth/state/auth_controller.dart';
import 'package:customer_app/features/cart/state/cart_controller.dart';
import 'package:customer_app/features/profile/presentation/profile_screen.dart';
import 'package:customer_app/features/wishlist/data/wishlist_api.dart';
import 'package:customer_app/features/wishlist/state/wishlist_controller.dart';
import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:provider/provider.dart';

/// Builds a fully in-memory auth graph so widget tests never touch plugin
/// channels (secure storage / shared_preferences) or the network.
({AuthController auth, ServerConfig config, ApiClient apiClient,
      CartController cart, WishlistController wishlist,
      LocaleController localeController, InMemoryKeyValueStore store})
    buildTestGraph() {
  final InMemoryKeyValueStore store = InMemoryKeyValueStore();
  final ServerConfig config = ServerConfig(InMemoryKeyValueStore());
  final ApiClient apiClient = ApiClient(serverConfig: config);
  final AuthController auth = AuthController(
    authApi: AuthApi(config),
    apiClient: apiClient,
    tokenStorage: InMemoryTokenStorage(),
    allowedRole: 'CUSTOMER',
  );
  auth.attach();
  return (
    auth: auth,
    config: config,
    apiClient: apiClient,
    cart: CartController(InMemoryKeyValueStore()),
    wishlist: WishlistController(WishlistApi(apiClient)),
    localeController: LocaleController(store),
    store: store,
  );
}

void main() {
  testWidgets('CustomerApp shows the login screen when signed out',
      (WidgetTester tester) async {
    final graph = buildTestGraph();
    await graph.auth.bootstrap(); // empty storage -> unauthenticated

    await tester.pumpWidget(
      CustomerApp(
        auth: graph.auth,
        serverConfig: graph.config,
        apiClient: graph.apiClient,
        cart: graph.cart,
        wishlist: graph.wishlist,
        localeController: graph.localeController,
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('বিডি কুইকমার্ট'), findsOneWidget);
    expect(find.byType(TextFormField), findsNWidgets(2));
    expect(find.text('Change server URL'), findsOneWidget);
  });

  test('Localizations resolve Bangla and English strings', () {
    final AppLocalizations bangla = AppLocalizations(const Locale('bn'));
    final AppLocalizations english = AppLocalizations(const Locale('en'));

    expect(bangla.isBangla, isTrue);
    expect(bangla.navHome, 'হোম');
    expect(english.navHome, 'Home');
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

  testWidgets('ProfileScreen language radio switches locale and persists it',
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
