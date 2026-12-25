import 'package:flutter/foundation.dart';

import '../data/wishlist_api.dart';

/// Lightweight client-side mirror of the server wishlist, used by product cards
/// and the detail screen to show saved state without one request per card.
/// The server remains the source of truth; the WishlistScreen always reloads.
class WishlistController extends ChangeNotifier {
  WishlistController(this._api);

  final WishlistApi _api;
  final Set<String> _productIds = <String>{};

  bool _loaded = false;
  String? _error;

  bool get loaded => _loaded;
  String? get error => _error;
  int get count => _productIds.length;

  bool has(String productPublicId) => _productIds.contains(productPublicId);

  Future<void> load() async {
    try {
      final wishlist = await _api.list();
      _productIds
        ..clear()
        ..addAll(wishlist.items.map((item) => item.productPublicId));
      _error = null;
    } on Object catch (error) {
      // Keep the last known ids on failure; never silently drop user state.
      _error = error.toString();
    } finally {
      _loaded = true;
      notifyListeners();
    }
  }

  /// Saves or unsaves a product. Returns the NEW saved state.
  /// Errors are rethrown so the caller can show feedback.
  Future<bool> toggle(String productPublicId) async {
    final bool wasSaved = has(productPublicId);
    try {
      if (wasSaved) {
        await _api.remove(productPublicId);
        _productIds.remove(productPublicId);
      } else {
        await _api.add(productPublicId);
        _productIds.add(productPublicId);
      }
      _error = null;
      notifyListeners();
      return !wasSaved;
    } on Object catch (error) {
      _error = error.toString();
      notifyListeners();
      rethrow;
    }
  }
}
