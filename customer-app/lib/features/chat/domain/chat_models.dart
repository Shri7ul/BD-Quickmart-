/// Models mirroring the backend chatbot DTOs
/// (`POST /customer/chat`, `GET /ai/status`).
class ChatProduct {
  ChatProduct({
    required this.id,
    required this.name,
    required this.price,
    required this.stock,
    this.imageUrl,
  });

  /// Product publicId (used for product detail and add-to-cart).
  final String id;
  final String name;
  final double price;
  final int stock;
  final String? imageUrl;

  factory ChatProduct.fromJson(Map<String, dynamic> json) => ChatProduct(
        id: json['id'] as String,
        name: json['name'] as String,
        price: (json['price'] as num).toDouble(),
        stock: json['stock'] as int? ?? 0,
        imageUrl: json['imageUrl'] as String?,
      );
}

class ChatReply {
  ChatReply({
    required this.reply,
    required this.products,
    required this.suggestedActions,
  });

  final String reply;
  final List<ChatProduct> products;

  /// Stable action tokens: view_products, add_to_cart, view_orders, retry.
  final List<String> suggestedActions;

  factory ChatReply.fromJson(Map<String, dynamic> json) => ChatReply(
        reply: json['reply'] as String? ?? '',
        products: ((json['products'] as List<dynamic>?) ?? const <dynamic>[])
            .map((e) => ChatProduct.fromJson(e as Map<String, dynamic>))
            .toList(),
        suggestedActions:
            ((json['suggestedActions'] as List<dynamic>?) ?? const <dynamic>[])
                .map((e) => e.toString())
                .toList(),
      );
}

class ChatTurn {
  ChatTurn({required this.role, required this.content});

  final String role;
  final String content;

  Map<String, dynamic> toJson() => <String, dynamic>{
        'role': role,
        'content': content,
      };
}

class AiStatus {
  AiStatus({required this.enabled, required this.provider});

  final bool enabled;
  final String provider;

  factory AiStatus.fromJson(Map<String, dynamic> json) => AiStatus(
        enabled: json['enabled'] as bool? ?? false,
        provider: json['provider'] as String? ?? 'groq',
      );
}
