import '../../catalog/domain/catalog_models.dart';

/// Order models mirroring the backend OrderResponse.
class OrderItemModel {
  OrderItemModel({
    required this.productPublicId,
    required this.productName,
    required this.unitPrice,
    required this.quantity,
    required this.lineTotal,
  });

  final String productPublicId;
  final String productName;
  final double unitPrice;
  final int quantity;
  final double lineTotal;

  factory OrderItemModel.fromJson(Map<String, dynamic> json) => OrderItemModel(
        productPublicId: json['productPublicId'] as String,
        productName: json['productName'] as String,
        unitPrice: (json['unitPrice'] as num).toDouble(),
        quantity: json['quantity'] as int,
        lineTotal: (json['lineTotal'] as num).toDouble(),
      );
}

class OrderEventModel {
  OrderEventModel({required this.status, required this.at, this.note});

  final String status;
  final DateTime at;
  final String? note;

  factory OrderEventModel.fromJson(Map<String, dynamic> json) => OrderEventModel(
        status: json['status'] as String,
        at: DateTime.parse(json['at'] as String),
        note: json['note'] as String?,
      );
}

class OrderModel {
  OrderModel({
    required this.publicId,
    required this.status,
    required this.subtotalAmount,
    required this.discountAmount,
    required this.deliveryFee,
    required this.totalAmount,
    required this.paymentMethod,
    required this.deliveryAddress,
    required this.contactPhone,
    this.notes,
    required this.customerName,
    this.riderName,
    required this.items,
    required this.events,
    required this.createdAt,
    required this.updatedAt,
  });

  final String publicId;
  final String status;
  final double subtotalAmount;
  final double discountAmount;
  final double deliveryFee;
  final double totalAmount;
  final String paymentMethod;
  final String deliveryAddress;
  final String contactPhone;
  final String? notes;
  final String customerName;
  final String? riderName;
  final List<OrderItemModel> items;
  final List<OrderEventModel> events;
  final DateTime createdAt;
  final DateTime updatedAt;

  bool get isDelivered => status == 'DELIVERED';

  /// Stable, locale-independent timestamp for order-history lists and detail.
  String get formattedCreatedAt {
    final DateTime local = createdAt.toLocal();
    String two(int value) => value.toString().padLeft(2, '0');
    return '${local.year}-${two(local.month)}-${two(local.day)} '
        '${two(local.hour)}:${two(local.minute)}';
  }

  factory OrderModel.fromJson(Map<String, dynamic> json) => OrderModel(
        publicId: json['publicId'] as String,
        status: json['status'] as String,
        subtotalAmount: (json['subtotalAmount'] as num).toDouble(),
        discountAmount: (json['discountAmount'] as num).toDouble(),
        deliveryFee: (json['deliveryFee'] as num).toDouble(),
        totalAmount: (json['totalAmount'] as num).toDouble(),
        paymentMethod: json['paymentMethod'] as String,
        deliveryAddress: json['deliveryAddress'] as String,
        contactPhone: json['contactPhone'] as String,
        notes: json['notes'] as String?,
        customerName: json['customerName'] as String? ?? 'Customer',
        riderName: json['riderName'] as String?,
        items: (json['items'] as List<dynamic>? ?? [])
            .map((e) => OrderItemModel.fromJson(e as Map<String, dynamic>))
            .toList(),
        events: (json['events'] as List<dynamic>? ?? [])
            .map((e) => OrderEventModel.fromJson(e as Map<String, dynamic>))
            .toList(),
        createdAt: DateTime.parse(json['createdAt'] as String),
        updatedAt: DateTime.parse(json['updatedAt'] as String),
      );
}

/// Mirrors backend OrderPageResponse for paged order history.
class OrderPageModel {
  OrderPageModel({
    required this.content,
    required this.page,
    required this.size,
    required this.totalElements,
    required this.totalPages,
    required this.last,
  });

  final List<OrderModel> content;
  final int page;
  final int size;
  final int totalElements;
  final int totalPages;
  final bool last;

  factory OrderPageModel.fromJson(Map<String, dynamic> json) => OrderPageModel(
        content: (json['content'] as List<dynamic>? ?? [])
            .map((e) => OrderModel.fromJson(e as Map<String, dynamic>))
            .toList(),
        page: json['page'] as int,
        size: json['size'] as int,
        totalElements: json['totalElements'] as int,
        totalPages: json['totalPages'] as int,
        last: json['last'] as bool,
      );
}

/// One line of a previous order re-evaluated against CURRENT catalog/stock.
/// The embedded [product] is the live server projection — never a historical
/// price — and is null only when the product was removed.
class ReorderItemModel {
  ReorderItemModel({
    required this.productPublicId,
    required this.productName,
    required this.requestedQuantity,
    required this.suggestedQuantity,
    required this.available,
    this.reason,
    this.product,
  });

  final String productPublicId;
  final String productName;
  final int requestedQuantity;
  final int suggestedQuantity;
  final bool available;
  final String? reason;
  final ProductModel? product;

  factory ReorderItemModel.fromJson(Map<String, dynamic> json) => ReorderItemModel(
        productPublicId: json['productPublicId'] as String,
        productName: json['productName'] as String,
        requestedQuantity: json['requestedQuantity'] as int,
        suggestedQuantity: json['suggestedQuantity'] as int,
        available: json['available'] as bool,
        reason: json['reason'] as String?,
        product: json['product'] == null
            ? null
            : ProductModel.fromJson(json['product'] as Map<String, dynamic>),
      );

  String get reasonLabel => switch (reason) {
        'PRODUCT_REMOVED' => 'No longer available',
        'PRODUCT_UNAVAILABLE' => 'Currently unavailable',
        'OUT_OF_STOCK' => 'Out of stock',
        _ => 'Cannot be reordered',
      };
}

/// Backend reorder preview. This is not a price quote: checkout recomputes.
class ReorderModel {
  ReorderModel({
    required this.sourceOrderPublicId,
    required this.totalItems,
    required this.reorderableItems,
    required this.items,
  });

  final String sourceOrderPublicId;
  final int totalItems;
  final int reorderableItems;
  final List<ReorderItemModel> items;

  factory ReorderModel.fromJson(Map<String, dynamic> json) => ReorderModel(
        sourceOrderPublicId: json['sourceOrderPublicId'] as String,
        totalItems: json['totalItems'] as int,
        reorderableItems: json['reorderableItems'] as int,
        items: (json['items'] as List<dynamic>? ?? [])
            .map((e) => ReorderItemModel.fromJson(e as Map<String, dynamic>))
            .toList(),
      );
}
