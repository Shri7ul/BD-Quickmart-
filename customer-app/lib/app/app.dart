import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

import '../core/network/api_client.dart';
import '../core/config/server_config.dart';
import '../core/localization/app_localizations.dart';
import '../core/localization/locale_controller.dart';
import '../core/router/app_router.dart';
import '../core/theme/app_theme.dart';
import '../features/auth/state/auth_controller.dart';
import '../features/cart/state/cart_controller.dart';
import '../features/wishlist/state/wishlist_controller.dart';

/// Root widget of the BD QuickMart customer application (Goal 02).
///
/// The [AuthController] and [ServerConfig] are provided to the whole tree so
/// any screen can read session/server state. The [GoRouter] is created once
/// and bound to the controller as its `refreshListenable`.
class CustomerApp extends StatefulWidget {
  const CustomerApp({
    super.key,
    required this.auth,
    required this.serverConfig,
    required this.apiClient,
    required this.cart,
    required this.wishlist,
    required this.localeController,
  });

  final AuthController auth;
  final ServerConfig serverConfig;
  final ApiClient apiClient;
  final CartController cart;
  final WishlistController wishlist;
  final LocaleController localeController;

  @override
  State<CustomerApp> createState() => _CustomerAppState();
}

class _CustomerAppState extends State<CustomerApp> {
  late final GoRouter _router = createAppRouter(widget.auth);

  @override
  Widget build(BuildContext context) {
    return MultiProvider(
      providers: [
        ChangeNotifierProvider<AuthController>.value(value: widget.auth),
        ChangeNotifierProvider<ServerConfig>.value(value: widget.serverConfig),
        Provider<ApiClient>.value(value: widget.apiClient),
        ChangeNotifierProvider<CartController>.value(value: widget.cart),
        ChangeNotifierProvider<WishlistController>.value(value: widget.wishlist),
        ChangeNotifierProvider<LocaleController>.value(value: widget.localeController),
      ],
      child: Consumer<LocaleController>(
        builder: (BuildContext context, LocaleController localeController, Widget? _) {
          return MaterialApp.router(
            title: 'BD QuickMart',
            debugShowCheckedModeBanner: false,
            theme: AppTheme.light,
            routerConfig: _router,
            localizationsDelegates: const [
              AppLocalizations.delegate,
              GlobalMaterialLocalizations.delegate,
              GlobalWidgetsLocalizations.delegate,
              GlobalCupertinoLocalizations.delegate,
            ],
            supportedLocales: AppLocalizations.supportedLocales,
            locale: localeController.locale,
          );
        },
      ),
    );
  }
}
