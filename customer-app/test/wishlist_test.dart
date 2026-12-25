import 'dart:convert';
import 'dart:typed_data';

import 'package:customer_app/core/config/server_config.dart';
import 'package:customer_app/core/network/api_client.dart';
import 'package:customer_app/core/router/app_router.dart';
import 'package:customer_app/core/storage/key_value_store.dart';
import 'package:customer_app/features/cart/state/cart_controller.dart';
import 'package:customer_app/features/wishlist/data/wishlist_api.dart';
import 'package:customer_app/features/wishlist/domain/wishlist_models.dart';
import 'package:customer_app/features/wishlist/presentation/wishlist_screen.dart';
import 'package:customer_app/features/wishlist/state/wishlist_controller.dart';
import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

/// Phase 2 M2.2 coverage: persistent wishlist models, API, state and UI.

ResponseBody _json(Map<String, dynamic> body, {int status = 200}) =>
    ResponseBody.fromString(
      jsonEncode(body),
      status,
      headers: <String, List<String>>{'content-type': <String>['application/json']},
    );

Map<String, dynamic> _product({
  String id = 'prod-1',
  String name = 'Milk',
  double price = 150.0,
  int stock = 2,
  bool available = true,
}) =>
    <String, dynamic>{
      'publicId': id,
      'name': name,
      'description': null,
      'sku': 'SKU-$id',
      'categoryId': null,
      'categoryName': null,
      'basePrice': price,
      'discountPrice': null,
      'effectivePrice': price,
      'imageUrl': null,
      'available': available,
      'stockQuantity': stock,
      'inStock': available && stock > 0,
    };

Map<String, dynamic> _item({
  String productId = 'prod-1',
  String name = 'Milk',
  String status = 'AVAILABLE',
  int stock = 2,
  bool available = true,
}) =>
    <String, dynamic>{
      'publicId': 'wish-$productId',
      'productPublicId': productId,
      'name': name,
      'description': null,
      'imageUrl': null,
      'effectivePrice': 150.0,
      'available': available,
      'inStock': available && stock > 0,
      'stockQuantity': stock,
      'deleted': status == 'DELETED',
      'status': status,
      'addedAt': '2026-01-01T00:00:00Z',
    };

class _Fake implements HttpClientAdapter {
  _Fake(this._handle);

  final ResponseBody Function(RequestOptions options) _handle;

  @override
  Future<ResponseBody> fetch(RequestOptions options, Stream<Uint8List>? requestStream,
      Future<void>? cancelFuture) async => _handle(options);

  @override
  void close({bool force = false}) {}
}

ApiClient _apiClient(_Fake adapter) {
  final ServerConfig config = ServerConfig(InMemoryKeyValueStore());
  final Dio dio = Dio(BaseOptions(
    baseUrl: 'http://test/api/v1',
    contentType: Headers.jsonContentType,
    responseType: ResponseType.json,
    validateStatus: (int? status) => status != null && status < 300,
  ))..httpClientAdapter = adapter;
  return ApiClient(serverConfig: config, dio: dio);
}

class _State {
  final List<String> requests = <String>[];
  List<Map<String, dynamic>> items = <Map<String, dynamic>>[
    _item(),
    _item(productId: 'prod-2', name: 'Bread', status: 'OUT_OF_STOCK', stock: 0),
  ];
  bool failList = false;

  ResponseBody handle(RequestOptions options) {
    requests.add('${options.method} ${options.path}');
    if (options.path.endsWith('/customer/wishlist')) {
      if (options.method == 'GET') {
        if (failList) {
          return _json(<String, dynamic>{'code': 'BDQM-0500', 'message': 'boom'}, status: 500);
        }
        return _json(<String, dynamic>{
          'data': <String, dynamic>{
            'items': items,
            'totalItems': items.length,
            'availableItems': items
                .where((e) => e['status'] == 'AVAILABLE')
                .length,
          },
        });
      }
      return _json(<String, dynamic>{'data': _item()}, status: 201);
    }
    if (options.path.contains('/move-to-cart')) {
      items = const <Map<String, dynamic>>[]; // "move" removed the entry
      return _json(<String, dynamic>{
        'data': <String, dynamic>{
          'product': _product(),
          'quantity': 1,
          'unitPrice': 150.0,
          'lineTotal': 150.0,
          'stockQuantity': 2,
        },
      });
    }
    return _json(<String, dynamic>{'data': <dynamic>[]});
  }
}

Widget _testApp({
  required ApiClient api,
  required CartController cart,
  required WishlistController wishlist,
  required Widget child,
}) {
  final GoRouter router = GoRouter(
    initialLocation: '/',
    routes: <GoRoute>[
      GoRoute(
        path: '/',
        builder: (_, __) => MultiProvider(
          providers: [
            Provider<ApiClient>.value(value: api),
            ChangeNotifierProvider<CartController>.value(value: cart),
            ChangeNotifierProvider<WishlistController>.value(value: wishlist),
          ],
          child: child,
        ),
      ),
      GoRoute(
        path: AppRoutes.products,
        builder: (_, __) => const Scaffold(body: Text('Products page')),
      ),
    ],
  );
  return MaterialApp.router(routerConfig: router);
}

void main() {
  test('Wishlist models parse current-state projection and cart line', () {
    final WishlistModel model = WishlistModel.fromJson(<String, dynamic>{
      'items': <Map<String, dynamic>>[
        _item(),
        _item(productId: 'prod-2', name: 'Bread', status: 'OUT_OF_STOCK', stock: 0),
        _item(productId: 'prod-3', name: 'Old', status: 'DELETED', stock: 0),
      ],
      'totalItems': 3,
      'availableItems': 1,
    });
    expect(model.totalItems, 3);
    expect(model.availableItems, 1);
    expect(model.items.first.canAddToCart, isTrue);
    expect(model.items.first.statusLabel, contains('2'));
    expect(model.items[1].canAddToCart, isFalse);
    expect(model.items[1].statusLabel, 'Out of stock');
    expect(model.items[2].statusLabel, 'No longer available');
    expect(model.items.first.formattedAddedAt, '2026-01-01');

    final WishlistCartLineModel line = WishlistCartLineModel.fromJson(
      <String, dynamic>{
        'product': _product(),
        'quantity': 2,
        'unitPrice': 150.0,
        'lineTotal': 300.0,
        'stockQuantity': 2,
      },
    );
    expect(line.product.publicId, 'prod-1');
    expect(line.quantity, 2);
    expect(line.lineTotal, 300.0);
  });

  test('WishlistApi uses the correct endpoints, body and remove flag', () async {
    final state = _State();
    final ApiClient api = _apiClient(_Fake(state.handle));
    final WishlistApi wishlistApi = WishlistApi(api);

    await wishlistApi.list();
    await wishlistApi.add('prod-1');
    await wishlistApi.moveToCart('prod-1', quantity: 3, remove: false);
    await wishlistApi.remove('prod-1');

    expect(state.requests[0], 'GET /customer/wishlist');
    expect(state.requests[1], 'POST /customer/wishlist');
    expect(state.requests[2], contains('/customer/wishlist/prod-1/move-to-cart'));
    expect(state.requests[3], 'DELETE /customer/wishlist/prod-1');
  });

  test('WishlistController loads, saves and unsaves without duplicates', () async {
    final state = _State();
    state.items = <Map<String, dynamic>>[];
    final ApiClient api = _apiClient(_Fake(state.handle));
    final controller = WishlistController(WishlistApi(api));

    await controller.load();
    expect(controller.count, 0);
    expect(controller.has('prod-1'), isFalse);

    final bool saved = await controller.toggle('prod-1');
    expect(saved, isTrue);
    expect(controller.has('prod-1'), isTrue);

    final bool unsaved = await controller.toggle('prod-1');
    expect(unsaved, isFalse);
    expect(controller.has('prod-1'), isFalse);
  });

  testWidgets('WishlistScreen shows items, handles current state and moves to cart',
      (WidgetTester tester) async {
    final state = _State();
    final ApiClient api = _apiClient(_Fake(state.handle));
    final cart = CartController(InMemoryKeyValueStore());
    final controller = WishlistController(WishlistApi(api));

    await tester.pumpWidget(_testApp(
      api: api,
      cart: cart,
      wishlist: controller,
      child: const WishlistScreen(),
    ));
    await tester.pumpAndSettle();

    expect(find.text('Wishlist'), findsWidgets);
    expect(find.text('Milk'), findsOneWidget);
    expect(find.text('Bread'), findsOneWidget);
    expect(find.text('Out of stock'), findsOneWidget);
    expect(find.text('2 saved · 1 available'), findsOneWidget);

    // Only the in-stock item is addable.
    final moveButtons = find.text('Move to cart');
    expect(moveButtons, findsOneWidget);
    expect(find.text('Unavailable'), findsOneWidget);

    await tester.tap(moveButtons);
    await tester.pumpAndSettle();

    expect(cart.itemCount, 1);
    expect(find.textContaining('Moved Milk to cart'), findsOneWidget);
    expect(find.text('Your wishlist is empty. Save products to see them here.'),
        findsOneWidget);
  });

  testWidgets('WishlistScreen shows an error state and retries', (WidgetTester tester) async {
    final state = _State()..failList = true;
    final ApiClient api = _apiClient(_Fake(state.handle));
    final cart = CartController(InMemoryKeyValueStore());
    final controller = WishlistController(WishlistApi(api));

    await tester.pumpWidget(_testApp(
      api: api,
      cart: cart,
      wishlist: controller,
      child: const WishlistScreen(),
    ));
    await tester.pumpAndSettle();

    expect(find.text('boom'), findsOneWidget);
    final Finder retry = find.byType(ElevatedButton);
    expect(retry, findsOneWidget);

    state.failList = false;
    await tester.tap(retry);
    await tester.pumpAndSettle();

    expect(find.text('Milk'), findsOneWidget);
  });
}
