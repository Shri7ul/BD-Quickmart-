import 'package:flutter/material.dart';

import 'app/app.dart';
import 'core/config/server_config.dart';
import 'core/localization/locale_controller.dart';
import 'core/network/api_client.dart';
import 'core/storage/prefs_store.dart';
import 'core/storage/token_storage.dart';
import 'features/auth/data/auth_api.dart';
import 'features/auth/state/auth_controller.dart';
import 'features/cart/state/cart_controller.dart';
import 'features/wishlist/data/wishlist_api.dart';
import 'features/wishlist/state/wishlist_controller.dart';

/// Wires the Goal 02 auth graph before the first frame:
/// settings -> server config -> HTTP clients -> controller -> bootstrap.
Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  final PrefsKeyValueStore prefs = await PrefsKeyValueStore.create();
  final ServerConfig serverConfig = ServerConfig(prefs);
  await serverConfig.load();
  final LocaleController localeController = LocaleController(prefs);
  await localeController.load();

  final ApiClient apiClient = ApiClient(serverConfig: serverConfig);
  final AuthApi authApi = AuthApi(serverConfig);
  final AuthController auth = AuthController(
    authApi: authApi,
    apiClient: apiClient,
    tokenStorage: SecureTokenStorage(),
    allowedRole: 'CUSTOMER',
  );

  auth.attach();
  await auth.bootstrap();

  final CartController cart = CartController(prefs);
  await cart.restore();

  final WishlistController wishlist = WishlistController(WishlistApi(apiClient));
  if (auth.status == AuthStatus.authenticated) {
    await wishlist.load();
  }

  runApp(CustomerApp(
    auth: auth,
    serverConfig: serverConfig,
    apiClient: apiClient,
    cart: cart,
    wishlist: wishlist,
    localeController: localeController,
  ));
}
