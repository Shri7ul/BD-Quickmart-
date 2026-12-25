// Phase 2 M2.2 wishlist models mirroring the backend projections.
// Nothing here snapshots price or stock: every value is the CURRENT server
// state returned by `GET /customer/wishlist`.

import '../../catalog/domain/catalog_models.dart';

class WishlistItemModel {
  WishlistItemModel({
    required this.publicId,
    required this.productPublicId,
    required this.name,
    this.description,
    this.imageUrl,
    required this.effectivePrice,
    required this.available,
    required this.inStock,
    required this.stockQuantity,
    required this.deleted,
    required this.status,
    required this.addedAt,
  });

  final String publicId;
  final String productPublicId;
  final String name;
  final String? description;
  final String? imageUrl;
  final double effectivePrice;
  final bool available;
  final bool inStock;
  final int stockQuantity;
  final bool deleted;
  final String status;
  final DateTime addedAt;

  static const String statusAvailable = 'AVAILABLE';
  static const String statusOutOfStock = 'OUT_OF_STOCK';
  static const String statusUnavailable = 'UNAVAILABLE';
  static const String statusDeleted = 'DELETED';

  bool get canAddToCart => status == statusAvailable;

  String get statusLabel => switch (status) {
        statusAvailable => 'In stock ($stockQuantity)',
        statusOutOfStock => 'Out of stock',
        statusUnavailable => 'Unavailable',
        statusDeleted => 'No longer available',
        _ => status.toLowerCase(),
      };

  String get formattedAddedAt =>
      '${addedAt.year.toString().padLeft(4, '0')}-'
      '${addedAt.month.toString().padLeft(2, '0')}-'
      '${addedAt.day.toString().padLeft(2, '0')}';

  factory WishlistItemModel.fromJson(Map<String, dynamic> json) => WishlistItemModel(
        publicId: json['publicId'] as String,
        productPublicId: json['productPublicId'] as String,
        name: json['name'] as String,
        description: json['description'] as String?,
        imageUrl: json['imageUrl'] as String?,
        effectivePrice: (json['effectivePrice'] as num).toDouble(),
        available: json['available'] as bool? ?? false,
        inStock: json['inStock'] as bool? ?? false,
        stockQuantity: json['stockQuantity'] as int? ?? 0,
        deleted: json['deleted'] as bool? ?? false,
        status: json['status'] as String? ?? statusUnavailable,
        addedAt: DateTime.parse(json['addedAt'] as String),
      );
}

class WishlistModel {
  WishlistModel({
    required this.items,
    required this.totalItems,
    required this.availableItems,
  });

  final List<WishlistItemModel> items;
  final int totalItems;
  final int availableItems;

  bool get isEmpty => items.isEmpty;

  factory WishlistModel.fromJson(Map<String, dynamic> json) {
    final list = (json['items'] as List<dynamic>?) ?? const <dynamic>[];
    return WishlistModel(
      items: list
          .map((e) => WishlistItemModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      totalItems: json['totalItems'] as int? ?? list.length,
      availableItems: json['availableItems'] as int? ?? 0,
    );
  }
}

/// A server-validated cart line derived from CURRENT price and stock.
class WishlistCartLineModel {
  WishlistCartLineModel({
    required this.product,
    required this.quantity,
    required this.unitPrice,
    required this.lineTotal,
    required this.stockQuantity,
  });

  final ProductModel product;
  final int quantity;
  final double unitPrice;
  final double lineTotal;
  final int stockQuantity;

  factory WishlistCartLineModel.fromJson(Map<String, dynamic> json) =>
      WishlistCartLineModel(
        product: ProductModel.fromJson(json['product'] as Map<String, dynamic>),
        quantity: json['quantity'] as int,
        unitPrice: (json['unitPrice'] as num).toDouble(),
        lineTotal: (json['lineTotal'] as num).toDouble(),
        stockQuantity: json['stockQuantity'] as int,
      );
}
