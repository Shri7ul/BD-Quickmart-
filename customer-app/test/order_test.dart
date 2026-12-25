import 'dart:convert';
import 'dart:typed_data';

import 'package:customer_app/core/config/server_config.dart';
import 'package:customer_app/core/network/api_client.dart';
import 'package:customer_app/core/router/app_router.dart';
import 'package:customer_app/core/storage/key_value_store.dart';
import 'package:customer_app/features/cart/state/cart_controller.dart';
import 'package:customer_app/features/orders/data/order_api.dart';
import 'package:customer_app/features/orders/domain/order_models.dart';
import 'package:customer_app/features/orders/presentation/orders_screen.dart';
import 'package:customer_app/features/orders/presentation/reorder_screen.dart';
import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

/// Phase 2 M2.1 coverage: paged order history and current-data reorder.

ResponseBody _json(Map<String, dynamic> body) => ResponseBody.fromString(
      jsonEncode(body),
      200,
      headers: <String, List<String>>{'content-type': <String>['application/json']},
    );

class _FakeAdapter implements HttpClientAdapter {
  _FakeAdapter(this._handle);

  final ResponseBody Function(RequestOptions options) _handle;

  @override
  Future<ResponseBody> fetch(RequestOptions options, Stream<Uint8List>? requestStream,
      Future<void>? cancelFuture) async => _handle(options);

  @override
  void close({bool force = false}) {}
}

ApiClient _apiClient(_FakeAdapter adapter) {
  final ServerConfig config = ServerConfig(InMemoryKeyValueStore());
  final Dio dio = Dio(BaseOptions(
    baseUrl: 'http://test/api/v1',
    contentType: Headers.jsonContentType,
    responseType: ResponseType.json,
    validateStatus: (int? status) => status != null && status < 300,
  ))..httpClientAdapter = adapter;
  return ApiClient(serverConfig: config, dio: dio);
}

Map<String, dynamic> _product({
  String id = 'prod-1',
  String name = 'Tomato',
  double price = 150.0,
  int stock = 2,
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
      'available': true,
      'stockQuantity': stock,
      'inStock': stock > 0,
    };

Map<String, dynamic> _order({String id = 'order-1'}) => <String, dynamic>{
      'publicId': id,
      'status': 'DELIVERED',
      'subtotalAmount': 140.0,
      'discountAmount': 0.0,
      'deliveryFee': 40.0,
      'totalAmount': 180.0,
      'paymentMethod': 'COD',
      'deliveryAddress': '123 Main Street, Dhaka',
      'contactPhone': '01700000000',
      'notes': null,
      'customerName': 'Test Customer',
      'riderName': null,
      'items': <Map<String, dynamic>>[
        <String, dynamic>{
          'productPublicId': 'prod-1',
          'productName': 'Tomato',
          'unitPrice': 140.0,
          'quantity': 1,
          'lineTotal': 140.0,
        }
      ],
      'events': <Map<String, dynamic>>[
        <String, dynamic>{
          'status': 'PENDING',
          'at': '2026-01-01T00:00:00Z',
          'note': 'Order placed',
        }
      ],
      'createdAt': '2026-01-01T00:00:00Z',
      'updatedAt': '2026-01-01T00:00:00Z',
    };

Map<String, dynamic> _reorder() => <String, dynamic>{
      'sourceOrderPublicId': 'order-1',
      'totalItems': 2,
      'reorderableItems': 1,
      'items': <Map<String, dynamic>>[
        <String, dynamic>{
          'productPublicId': 'prod-1',
          'productName': 'Tomato',
          'requestedQuantity': 5,
          'suggestedQuantity': 2,
          'available': true,
          'product': _product(),
        },
        <String, dynamic>{
          'productPublicId': 'prod-2',
          'productName': 'Rice',
          'requestedQuantity': 1,
          'suggestedQuantity': 0,
          'available': false,
          'reason': 'OUT_OF_STOCK',
          'product': _product(id: 'prod-2', name: 'Rice', price: 100.0, stock: 0),
        },
      ],
    };

ResponseBody _handle(RequestOptions options) {
  final String path = options.path;
  if (path.endsWith('/customer/orders/page')) {
    final int page = int.parse(options.queryParameters['page']?.toString() ?? '0');
    return _json(<String, dynamic>{
      'data': <String, dynamic>{
        'content': <Map<String, dynamic>>[_order(id: 'order-${page + 1}')],
        'page': page,
        'size': 10,
        'totalElements': 2,
        'totalPages': 2,
        'last': page == 1,
      },
    });
  }
  if (path.endsWith('/reorder')) {
    return _json(<String, dynamic>{'data': _reorder()});
  }
  if (path.endsWith('/customer/orders')) {
    return _json(<String, dynamic>{
      'data': <Map<String, dynamic>>[_order()],
    });
  }
  if (path.endsWith('/customer/orders/order-1')) {
    return _json(<String, dynamic>{'data': _order()});
  }
  return _json(<String, dynamic>{'data': <dynamic>[]});
}

Widget _testApp({
  required ApiClient api,
  required CartController cart,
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
          ],
          child: child,
        ),
      ),
      GoRoute(
        path: AppRoutes.cart,
        builder: (_, __) => const Scaffold(body: Text('Cart page')),
      ),
    ],
  );
  return MaterialApp.router(routerConfig: router);
}

void main() {
  test('OrderPageModel and ReorderModel parse the backend projections', () {
    final OrderPageModel page = OrderPageModel.fromJson(<String, dynamic>{
      'content': <Map<String, dynamic>>[_order()],
      'page': 0,
      'size': 10,
      'totalElements': 1,
      'totalPages': 1,
      'last': true,
    });
    expect(page.content, hasLength(1));
    expect(page.content.first.formattedCreatedAt, contains('2026-01-01'));

    final ReorderModel preview = ReorderModel.fromJson(_reorder());
    expect(preview.reorderableItems, 1);
    expect(preview.items.first.product!.effectivePrice, 150.0);
    expect(preview.items.first.suggestedQuantity, 2);
    expect(preview.items.last.reasonLabel, 'Out of stock');
  });

  test('OrderApi uses the paged history and reorder endpoints', () async {
    final List<String> paths = <String>[];
    final ApiClient api = _apiClient(_FakeAdapter((RequestOptions options) {
      paths.add('${options.method} ${options.path}?${options.queryParameters}');
      return _handle(options);
    }));
    final OrderApi orderApi = OrderApi(api);

    final OrderPageModel page = await orderApi.ordersPage(page: 1, size: 10);
    expect(page.page, 1);
    expect(paths.first, contains('GET /customer/orders/page'));
    expect(paths.first, contains('page: 1'));

    final ReorderModel preview = await orderApi.reorder('order-1');
    expect(preview.totalItems, 2);
    expect(paths.last, contains('POST /customer/orders/order-1/reorder'));
  });

  testWidgets('OrdersScreen shows history date, reorder action and load-more paging',
      (WidgetTester tester) async {
    final ApiClient api = _apiClient(_FakeAdapter(_handle));
    final CartController cart = CartController(InMemoryKeyValueStore());
    await tester.pumpWidget(_testApp(
      api: api,
      cart: cart,
      child: const OrdersScreen(),
    ));
    await tester.pumpAndSettle();

    expect(find.textContaining('2026-01-01'), findsWidgets);
    expect(find.text('Reorder'), findsOneWidget);
    expect(find.text('Load more'), findsOneWidget);

    await tester.tap(find.text('Load more'));
    await tester.pumpAndSettle();

    expect(find.text('Order order-2'), findsOneWidget);
    expect(find.text('Load more'), findsNothing); // second page is the last
  });

  testWidgets('ReorderScreen adds only current-available items, clamped to stock',
      (WidgetTester tester) async {
    final ApiClient api = _apiClient(_FakeAdapter(_handle));
    final CartController cart = CartController(InMemoryKeyValueStore());
    await tester.pumpWidget(_testApp(
      api: api,
      cart: cart,
      child: const ReorderScreen(publicId: 'order-1'),
    ));
    await tester.pumpAndSettle();

    expect(find.text('1 of 2 item(s) can be reordered'), findsOneWidget);
    expect(find.textContaining('৳150.00 each'), findsOneWidget);
    expect(find.text('Out of stock'), findsOneWidget);

    await tester.tap(find.text('Add 1 item(s) to cart'));
    await tester.pumpAndSettle();

    expect(cart.lines, hasLength(1));
    expect(cart.lines.first.product.publicId, 'prod-1');
    // Requested 5 but only 2 are in stock now — historical quantity is not trusted.
    expect(cart.lines.first.quantity, 2);
    expect(find.text('Cart page'), findsOneWidget);
  });
}
