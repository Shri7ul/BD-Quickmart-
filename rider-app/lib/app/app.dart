import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

import '../core/config/server_config.dart';
import '../core/localization/app_localizations.dart';
import '../core/localization/locale_controller.dart';
import '../core/network/api_client.dart';
import '../core/router/app_router.dart';
import '../core/theme/app_theme.dart';
import '../features/auth/state/auth_controller.dart';

/// Root widget of the BD QuickMart rider application (Goal 02).
///
/// The [AuthController] and [ServerConfig] are provided to the whole tree so
/// any screen can read session/server state. The [GoRouter] is created once
/// and bound to the controller as its `refreshListenable`.
class RiderApp extends StatefulWidget {
  const RiderApp({
    super.key,
    required this.auth,
    required this.serverConfig,
    required this.apiClient,
    required this.localeController,
  });

  final AuthController auth;
  final ServerConfig serverConfig;
  final ApiClient apiClient;
  final LocaleController localeController;

  @override
  State<RiderApp> createState() => _RiderAppState();
}

class _RiderAppState extends State<RiderApp> {
  late final GoRouter _router = createAppRouter(widget.auth);

  @override
  Widget build(BuildContext context) {
    return MultiProvider(
      providers: [
        ChangeNotifierProvider<AuthController>.value(value: widget.auth),
        ChangeNotifierProvider<ServerConfig>.value(value: widget.serverConfig),
        Provider<ApiClient>.value(value: widget.apiClient),
        ChangeNotifierProvider<LocaleController>.value(value: widget.localeController),
      ],
      child: Consumer<LocaleController>(
        builder: (BuildContext context, LocaleController localeController, Widget? _) {
          return MaterialApp.router(
            title: 'BD QuickMart Rider',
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
