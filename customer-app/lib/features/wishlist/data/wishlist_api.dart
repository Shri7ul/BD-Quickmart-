import '../../../core/network/api_client.dart';
import '../domain/wishlist_models.dart';

/// Customer wishlist API. All calls are authenticated by [ApiClient].
class WishlistApi {
  WishlistApi(this._api);

  final ApiClient _api;

  Future<WishlistModel> list() async {
    final body = await _api.get('/customer/wishlist');
    // ApiClient unwraps a Map `data` automatically; tolerate both shapes.
    final Map<String, dynamic> payload =
        (body['data'] is Map<String, dynamic> ? body['data'] : body) as Map<String, dynamic>;
    return WishlistModel.fromJson(payload);
  }

  Future<void> add(String productPublicId) async {
    await _api.post('/customer/wishlist', data: <String, dynamic>{
      'productPublicId': productPublicId,
    });
  }

  Future<void> remove(String productPublicId) async {
    await _api.delete('/customer/wishlist/$productPublicId');
  }

  /// Returns a CURRENT-price/stock validated line for the local cart.
  /// [remove] defaults to true so this is a true "move" from the wishlist.
  Future<WishlistCartLineModel> moveToCart(
    String productPublicId, {
    int quantity = 1,
    bool remove = true,
  }) async {
    final body = await _api.post(
      '/customer/wishlist/$productPublicId/move-to-cart',
      data: <String, dynamic>{'quantity': quantity},
      queryParameters: <String, dynamic>{'remove': remove},
    );
    return WishlistCartLineModel.fromJson(body);
  }
}
