import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:provider/provider.dart';
import 'package:rider_app/core/config/server_config.dart';
import 'package:rider_app/core/network/api_client.dart';
import 'package:rider_app/core/storage/key_value_store.dart';
import 'package:rider_app/features/assignments/data/rider_api.dart';
import 'package:rider_app/features/dashboard/presentation/dashboard_screen.dart';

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

void main() {
  test('RiderApi reads availability from GET /rider/availability', () async {
    final ApiClient api = _apiClient(_FakeAdapter((RequestOptions options) {
      expect(options.method, 'GET');
      expect(options.path, '/rider/availability');
      return _json(<String, dynamic>{
        'data': <String, dynamic>{'online': true},
      });
    }));

    expect(await RiderApi(api).availability(), isTrue);
  });

  testWidgets('DashboardScreen initialises online state from the server',
      (WidgetTester tester) async {
    final ApiClient api = _apiClient(_FakeAdapter((RequestOptions options) {
      if (options.path.endsWith('/rider/orders/assigned')) {
        return _json(<String, dynamic>{'data': <dynamic>[]});
      }
      if (options.path.endsWith('/rider/availability')) {
        return _json(<String, dynamic>{
          'data': <String, dynamic>{'online': true},
        });
      }
      return _json(<String, dynamic>{'data': <String, dynamic>{}});
    }));

    await tester.pumpWidget(
      Provider<ApiClient>.value(
        value: api,
        child: const MaterialApp(home: DashboardScreen()),
      ),
    );
    await tester.pumpAndSettle();

    final Switch toggle = tester.widget<Switch>(find.byType(Switch));
    expect(toggle.value, isTrue);
    expect(find.text('Online — ready for deliveries'), findsOneWidget);
  });
}
