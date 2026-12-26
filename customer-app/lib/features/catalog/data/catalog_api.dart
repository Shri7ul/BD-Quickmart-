import '../../../core/network/api_client.dart';
import '../domain/catalog_models.dart';

/// Customer catalog API. All data comes from the live backend.
///
/// Search, filtering and sorting are executed by the backend
/// (`GET /customer/products`): `q` is typo-tolerant and understands
/// Bangla/Banglish terms, and `sort` is one of relevance, price_asc,
/// price_desc, name_asc or newest.
class CatalogApi {
  CatalogApi(this._api);

  final ApiClient _api;

  Future<List<CategoryModel>> categories() async {
    final body = await _api.get('/customer/categories');
    final list = (body['data'] as List<dynamic>?) ?? const <dynamic>[];
    return list
        .map((e) => CategoryModel.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<List<ProductModel>> products({
    String? search,
    int? categoryId,
    double? minPrice,
    double? maxPrice,
    bool? inStock,
    String? sort,
    int? page,
    int? size,
  }) async {
    final query = <String, dynamic>{
      if (search != null && search.trim().isNotEmpty) 'q': search.trim(),
      if (categoryId != null) 'categoryId': categoryId,
      if (minPrice != null) 'minPrice': minPrice,
      if (maxPrice != null) 'maxPrice': maxPrice,
      if (inStock != null) 'inStock': inStock,
      if (sort != null && sort.isNotEmpty) 'sort': sort,
      if (page != null) 'page': page,
      if (size != null) 'size': size,
    };
    final body = await _api.get('/customer/products', queryParameters: query);
    final list = (body['data'] as List<dynamic>?) ?? const <dynamic>[];
    return list
        .map((e) => ProductModel.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  /// Up to 8 product-name suggestions for the search box.
  Future<List<String>> suggest(String query) async {
    final trimmed = query.trim();
    if (trimmed.isEmpty) return const <String>[];
    final body = await _api.get(
      '/customer/products/suggest',
      queryParameters: <String, dynamic>{'q': trimmed},
    );
    final list = (body['data'] as List<dynamic>?) ?? const <dynamic>[];
    return list.map((e) => e.toString()).toList();
  }

  Future<ProductModel> product(String publicId) async {
    final body = await _api.get('/customer/products/$publicId');
    return ProductModel.fromJson(body);
  }

  /// Products often bought together with [publicId] (SQL co-occurrence).
  Future<List<ProductModel>> frequentlyBoughtTogether(String publicId) async {
    final body =
        await _api.get('/customer/products/$publicId/frequently-bought-together');
    return _productList(body);
  }

  /// The authenticated customer's own past delivered items, most frequent first.
  Future<List<ProductModel>> buyAgain() async {
    final body = await _api.get('/customer/recommendations/buy-again');
    return _productList(body);
  }

  /// Most popular products from the last 30 days of delivered orders.
  Future<List<ProductModel>> popular() async {
    final body = await _api.get('/customer/products/popular');
    return _productList(body);
  }

  List<ProductModel> _productList(Map<String, dynamic> body) {
    final list = (body['data'] as List<dynamic>?) ?? const <dynamic>[];
    return list
        .map((e) => ProductModel.fromJson(e as Map<String, dynamic>))
        .toList();
  }
}
