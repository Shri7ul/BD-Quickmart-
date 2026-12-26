import 'dart:convert';
import 'dart:typed_data';

import 'package:customer_app/core/config/server_config.dart';
import 'package:customer_app/core/localization/app_localizations.dart';
import 'package:customer_app/core/network/api_client.dart';
import 'package:customer_app/core/storage/key_value_store.dart';
import 'package:customer_app/features/cart/state/cart_controller.dart';
import 'package:customer_app/features/catalog/data/catalog_api.dart';
import 'package:customer_app/features/chat/data/chat_api.dart';
import 'package:customer_app/features/chat/domain/chat_models.dart';
import 'package:customer_app/features/chat/presentation/chat_screen.dart';
import 'package:customer_app/features/home/presentation/home_screen.dart';
import 'package:customer_app/features/products/presentation/products_screen.dart';
import 'package:customer_app/features/wishlist/data/wishlist_api.dart';
import 'package:customer_app/features/wishlist/state/wishlist_controller.dart';
import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:provider/provider.dart';

/// Step 2 coverage: backend-driven search/sort params, suggestions, product
/// recommendations, and the AI chat screen states.

ResponseBody _json(Map<String, dynamic> body, {int status = 200}) =>
    ResponseBody.fromString(
      jsonEncode(body),
      status,
      headers: <String, List<String>>{
        'content-type': <String>['application/json']
      },
    );

class _FakeAdapter implements HttpClientAdapter {
  _FakeAdapter(this._handle);

  final ResponseBody Function(RequestOptions options) _handle;

  @override
  Future<ResponseBody> fetch(RequestOptions options,
          Stream<Uint8List>? requestStream, Future<void>? cancelFuture) async =>
      _handle(options);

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

Map<String, dynamic> _productJson({
  String publicId = 'prod-1',
  String name = 'Tomato',
  int stock = 5,
}) =>
    <String, dynamic>{
      'publicId': publicId,
      'name': name,
      'description': 'Fresh',
      'sku': 'SKU-1',
      'categoryId': 1,
      'categoryName': 'Vegetables',
      'basePrice': 40.0,
      'discountPrice': null,
      'effectivePrice': 40.0,
      'imageUrl': null,
      'available': true,
      'stockQuantity': stock,
      'inStock': stock > 0,
    };

Widget _wrap(Widget child, ApiClient api, CartController cart) => MaterialApp(
      locale: const Locale('en'),
      supportedLocales: AppLocalizations.supportedLocales,
      localizationsDelegates: const [AppLocalizations.delegate],
      home: MultiProvider(
        providers: [
          Provider<ApiClient>.value(value: api),
          ChangeNotifierProvider<CartController>.value(value: cart),
          ChangeNotifierProvider<WishlistController>.value(
            value: WishlistController(WishlistApi(api)),
          ),
        ],
        child: child,
      ),
    );

void main() {
  test('CatalogApi sends backend search, filter and sort parameters', () async {
    late RequestOptions captured;
    final ApiClient api = _apiClient(_FakeAdapter((RequestOptions options) {
      captured = options;
      return _json(<String, dynamic>{'data': <dynamic>[]});
    }));

    await CatalogApi(api).products(
      search: 'ricw',
      categoryId: 2,
      minPrice: 10,
      maxPrice: 50,
      inStock: true,
      sort: 'price_asc',
      page: 1,
      size: 20,
    );

    expect(captured.queryParameters['q'], 'ricw');
    expect(captured.queryParameters['categoryId'], 2);
    expect(captured.queryParameters['minPrice'], 10);
    expect(captured.queryParameters['maxPrice'], 50);
    expect(captured.queryParameters['inStock'], true);
    expect(captured.queryParameters['sort'], 'price_asc');
    expect(captured.queryParameters['page'], 1);
    expect(captured.queryParameters['size'], 20);
  });

  test('CatalogApi.suggest parses the suggestion list', () async {
    final ApiClient api = _apiClient(_FakeAdapter((RequestOptions options) =>
        _json(<String, dynamic>{
          'data': <String>['Rice', 'Rice flour']
        })));

    final List<String> suggestions = await CatalogApi(api).suggest('ric');

    expect(suggestions, <String>['Rice', 'Rice flour']);
  });

  test('ChatApi sends message + history and parses reply/products/actions',
      () async {
    late RequestOptions captured;
    final ApiClient api = _apiClient(_FakeAdapter((RequestOptions options) {
      captured = options;
      return _json(<String, dynamic>{
        'data': <String, dynamic>{
          'reply': 'Rice is 60 taka.',
          'products': <Map<String, dynamic>>[
            <String, dynamic>{
              'id': 'p1',
              'name': 'Rice',
              'price': 60.0,
              'stock': 10,
            }
          ],
          'suggestedActions': <String>['add_to_cart'],
        },
      });
    }));

    final ChatReply reply = await ChatApi(api).send(
      'rice?',
      <ChatTurn>[ChatTurn(role: 'user', content: 'hi')],
    );

    expect(reply.reply, 'Rice is 60 taka.');
    expect(reply.products.single.id, 'p1');
    expect(reply.products.single.price, 60.0);
    expect(reply.products.single.stock, 10);
    expect(reply.suggestedActions, <String>['add_to_cart']);
    final Map<String, dynamic> data = captured.data as Map<String, dynamic>;
    expect(data['message'], 'rice?');
    expect((data['history'] as List<dynamic>).single['content'], 'hi');
  });

  testWidgets('ChatScreen sends a message, shows a product card and adds to cart',
      (WidgetTester tester) async {
    final ApiClient api = _apiClient(_FakeAdapter((RequestOptions options) {
      if (options.path.endsWith('/ai/status')) {
        return _json(<String, dynamic>{
          'data': <String, dynamic>{'enabled': true, 'provider': 'groq'}
        });
      }
      return _json(<String, dynamic>{
        'data': <String, dynamic>{
          'reply': 'Rice is 60 taka.',
          'products': <Map<String, dynamic>>[
            <String, dynamic>{
              'id': 'p1',
              'name': 'Rice',
              'price': 60.0,
              'stock': 10,
            }
          ],
          'suggestedActions': <String>['view_products', 'add_to_cart'],
        },
      });
    }));
    final CartController cart = CartController(InMemoryKeyValueStore());

    await tester.pumpWidget(_wrap(const ChatScreen(), api, cart));
    await tester.pumpAndSettle();

    await tester.enterText(find.byType(TextField), 'rice price?');
    await tester.tap(find.byIcon(Icons.send));
    await tester.pumpAndSettle();

    expect(find.text('Rice is 60 taka.'), findsOneWidget);
    expect(find.text('Rice'), findsOneWidget);
    expect(find.text('View products'), findsOneWidget);

    await tester.tap(find.widgetWithText(ElevatedButton, 'Add to cart'));
    await tester.pumpAndSettle();
    expect(cart.itemCount, 1);
  });

  testWidgets('ChatScreen shows the rate-limit state on HTTP 429',
      (WidgetTester tester) async {
    final ApiClient api = _apiClient(_FakeAdapter((RequestOptions options) {
      if (options.path.endsWith('/ai/status')) {
        return _json(<String, dynamic>{
          'data': <String, dynamic>{'enabled': true, 'provider': 'groq'}
        });
      }
      return _json(
        <String, dynamic>{
          'code': 'BDQM-0429',
          'message': 'Too many chat requests.',
        },
        status: 429,
      );
    }));
    final CartController cart = CartController(InMemoryKeyValueStore());

    await tester.pumpWidget(_wrap(const ChatScreen(), api, cart));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), 'hello');
    await tester.tap(find.byIcon(Icons.send));
    await tester.pumpAndSettle();

    expect(
      find.text('Too many messages. Please wait a minute and try again.'),
      findsOneWidget,
    );
  });

  testWidgets('ChatScreen hides the composer when AI is disabled',
      (WidgetTester tester) async {
    final ApiClient api = _apiClient(_FakeAdapter((RequestOptions options) =>
        _json(<String, dynamic>{
          'data': <String, dynamic>{'enabled': false, 'provider': 'groq'}
        })));
    final CartController cart = CartController(InMemoryKeyValueStore());

    await tester.pumpWidget(_wrap(const ChatScreen(), api, cart));
    await tester.pumpAndSettle();

    expect(find.text('AI assistant is unavailable right now.'), findsOneWidget);
    expect(find.byType(TextField), findsNothing);
  });

  testWidgets('HomeScreen shows Buy again and Popular now and hides chat when AI is off',
      (WidgetTester tester) async {
    final ApiClient api = _apiClient(_FakeAdapter((RequestOptions options) {
      final String path = options.path;
      if (path.endsWith('/customer/categories')) {
        return _json(<String, dynamic>{
          'data': <Map<String, dynamic>>[
            <String, dynamic>{'id': 1, 'publicId': 'cat-1', 'name': 'Grocery'}
          ],
        });
      }
      if (path.endsWith('/ai/status')) {
        return _json(<String, dynamic>{
          'data': <String, dynamic>{'enabled': false, 'provider': 'groq'}
        });
      }
      if (path.endsWith('/customer/recommendations/buy-again')) {
        return _json(<String, dynamic>{
          'data': <Map<String, dynamic>>[
            _productJson(publicId: 'p-rice', name: 'Rice', stock: 5)
          ],
        });
      }
      if (path.endsWith('/customer/products/popular')) {
        return _json(<String, dynamic>{
          'data': <Map<String, dynamic>>[
            _productJson(publicId: 'p-dal', name: 'Dal', stock: 5)
          ],
        });
      }
      return _json(<String, dynamic>{
        'data': <Map<String, dynamic>>[
          _productJson(publicId: 'p-oil', name: 'Oil', stock: 5)
        ],
      });
    }));
    final CartController cart = CartController(InMemoryKeyValueStore());

    await tester.pumpWidget(_wrap(const HomeScreen(), api, cart));
    await tester.pumpAndSettle();

    expect(find.text('Buy again'), findsOneWidget);
    expect(find.text('Popular now'), findsOneWidget);
    expect(find.text('Rice'), findsWidgets);
    expect(find.text('Dal'), findsWidgets);
    expect(find.text('AI assistant'), findsNothing);
  });

  testWidgets('ProductsScreen fetches debounced suggestions and applies one',
      (WidgetTester tester) async {
    final List<RequestOptions> productRequests = <RequestOptions>[];
    final ApiClient api = _apiClient(_FakeAdapter((RequestOptions options) {
      final String path = options.path;
      if (path.endsWith('/customer/categories')) {
        return _json(<String, dynamic>{'data': <dynamic>[]});
      }
      if (path.endsWith('/customer/products/suggest')) {
        return _json(<String, dynamic>{
          'data': <String>['Rice']
        });
      }
      if (path.endsWith('/customer/products')) {
        productRequests.add(options);
        return _json(<String, dynamic>{'data': <dynamic>[]});
      }
      return _json(<String, dynamic>{'data': <dynamic>[]});
    }));
    final CartController cart = CartController(InMemoryKeyValueStore());

    await tester.pumpWidget(_wrap(const ProductsScreen(), api, cart));
    await tester.pumpAndSettle();
    expect(productRequests, hasLength(1));

    await tester.enterText(find.byType(TextField).first, 'ric');
    await tester.pump(const Duration(milliseconds: 100));
    await tester.pump(const Duration(milliseconds: 350));
    await tester.pumpAndSettle();

    expect(find.text('Rice'), findsOneWidget);

    await tester.tap(find.text('Rice'));
    await tester.pumpAndSettle();
    expect(productRequests.last.queryParameters['q'], 'Rice');
  });
}
