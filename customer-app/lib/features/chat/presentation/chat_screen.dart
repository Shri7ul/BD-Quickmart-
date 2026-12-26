import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

import '../../../core/localization/app_localizations.dart';
import '../../../core/network/api_client.dart';
import '../../../core/router/app_router.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/app_scaffold.dart';
import '../../cart/state/cart_controller.dart';
import '../../catalog/domain/catalog_models.dart';
import '../data/chat_api.dart';
import '../domain/chat_models.dart';

/// Chatbot screen: message bubbles, typing indicator, product cards that open
/// the product detail or add to the local cart, and error / rate-limit states.
/// The entry point is hidden on Home when `GET /ai/status` reports disabled.
class ChatScreen extends StatefulWidget {
  const ChatScreen({super.key});

  @override
  State<ChatScreen> createState() => _ChatScreenState();
}

class _ChatBubble {
  _ChatBubble({
    required this.fromUser,
    required this.text,
    this.products = const <ChatProduct>[],
    this.actions = const <String>[],
  });

  final bool fromUser;
  final String text;
  final List<ChatProduct> products;
  final List<String> actions;
}

class _ChatScreenState extends State<ChatScreen> {
  late final ChatApi _api;
  final TextEditingController _input = TextEditingController();
  final ScrollController _scroll = ScrollController();
  final List<_ChatBubble> _bubbles = <_ChatBubble>[];
  final List<ChatTurn> _history = <ChatTurn>[];
  bool _loadingStatus = true;
  bool _enabled = false;
  bool _sending = false;
  String? _error;
  bool _rateLimited = false;
  String? _lastUserMessage;

  @override
  void initState() {
    super.initState();
    _api = ChatApi(context.read<ApiClient>());
    _loadStatus();
  }

  @override
  void dispose() {
    _input.dispose();
    _scroll.dispose();
    super.dispose();
  }

  Future<void> _loadStatus() async {
    try {
      final AiStatus status = await _api.status();
      if (!mounted) return;
      setState(() {
        _enabled = status.enabled;
        _loadingStatus = false;
      });
    } on Object {
      if (!mounted) return;
      setState(() {
        _enabled = false;
        _loadingStatus = false;
      });
    }
  }

  Future<void> _send(String raw, {bool addUserBubble = true}) async {
    final String text = raw.trim();
    if (text.isEmpty || _sending) return;
    _lastUserMessage = text;
    setState(() {
      if (addUserBubble) {
        _bubbles.add(_ChatBubble(fromUser: true, text: text));
        _input.clear();
      }
      _sending = true;
      _error = null;
      _rateLimited = false;
    });
    _scrollToEnd();
    try {
      final ChatReply reply =
          await _api.send(text, List<ChatTurn>.from(_history));
      if (!mounted) return;
      setState(() {
        _history.add(ChatTurn(role: 'user', content: text));
        _history.add(ChatTurn(role: 'assistant', content: reply.reply));
        _bubbles.add(_ChatBubble(
          fromUser: false,
          text: reply.reply,
          products: reply.products,
          actions: reply.suggestedActions,
        ));
      });
    } on ApiException catch (error) {
      if (!mounted) return;
      final AppLocalizations l10n = AppLocalizations.of(context);
      final bool limited = error.statusCode == 429;
      setState(() {
        _rateLimited = limited;
        _error = limited ? l10n.chatRateLimited : l10n.chatError;
      });
    } on Object {
      if (!mounted) return;
      setState(() {
        _rateLimited = false;
        _error = AppLocalizations.of(context).chatError;
      });
    } finally {
      if (mounted) setState(() => _sending = false);
      _scrollToEnd();
    }
  }

  void _scrollToEnd() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!_scroll.hasClients) return;
      _scroll.animateTo(
        _scroll.position.maxScrollExtent,
        duration: const Duration(milliseconds: 200),
        curve: Curves.easeOut,
      );
    });
  }

  void _handleAction(String action) {
    switch (action) {
      case 'view_products':
        context.go(AppRoutes.products);
        break;
      case 'view_orders':
        context.go(AppRoutes.orders);
        break;
      case 'retry':
        final String? last = _lastUserMessage;
        if (last != null) _send(last, addUserBubble: false);
        break;
      default:
        // 'add_to_cart' is a hint: the user adds products from the cards.
        break;
    }
  }

  Future<void> _addProduct(ChatProduct product, CartController cart) async {
    if (product.stock <= 0) return;
    final ProductModel model = ProductModel(
      publicId: product.id,
      name: product.name,
      basePrice: product.price,
      discountPrice: null,
      effectivePrice: product.price,
      imageUrl: product.imageUrl,
      available: true,
      stockQuantity: product.stock,
      inStock: true,
    );
    await cart.add(model);
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(AppLocalizations.of(context).chatAddedToCart)),
    );
  }

  @override
  Widget build(BuildContext context) {
    final AppLocalizations l10n = AppLocalizations.of(context);
    final CartController cart = context.watch<CartController>();

    return AppScaffold(
      title: l10n.aiAssistant,
      body: _loadingStatus
          ? const Center(child: CircularProgressIndicator())
          : !_enabled
              ? Center(
                  child: Padding(
                    padding: const EdgeInsets.all(24),
                    child: Text(l10n.chatUnavailable, textAlign: TextAlign.center),
                  ),
                )
              : Column(
                  children: [
                    Expanded(
                      child: ListView(
                        controller: _scroll,
                        children: [
                          _AssistantBubble(
                            text: l10n.chatWelcome,
                            products: const <ChatProduct>[],
                            actions: const <String>[],
                            onAdd: (product) => _addProduct(product, cart),
                            onAction: _handleAction,
                          ),
                          ..._bubbles.map((bubble) => bubble.fromUser
                              ? _UserBubble(text: bubble.text)
                              : _AssistantBubble(
                                  text: bubble.text,
                                  products: bubble.products,
                                  actions: bubble.actions,
                                  onAdd: (product) => _addProduct(product, cart),
                                  onAction: _handleAction,
                                )),
                          if (_sending) _TypingBubble(text: l10n.chatTyping),
                        ],
                      ),
                    ),
                    if (_error != null)
                      Container(
                        width: double.infinity,
                        margin: const EdgeInsets.only(top: 8),
                        padding: const EdgeInsets.all(10),
                        decoration: BoxDecoration(
                          color: _rateLimited
                              ? const Color(0xFFFFF3E0)
                              : const Color(0xFFFFEBEE),
                          borderRadius: BorderRadius.circular(AppTheme.radius),
                        ),
                        child: Row(
                          children: [
                            Expanded(
                              child: Text(
                                _error!,
                                style: TextStyle(
                                  color: _rateLimited
                                      ? AppTheme.warning
                                      : AppTheme.error,
                                ),
                              ),
                            ),
                            if (_lastUserMessage != null)
                              TextButton(
                                onPressed: _sending
                                    ? null
                                    : () => _send(_lastUserMessage!,
                                        addUserBubble: false),
                                child: Text(l10n.chatTryAgain),
                              ),
                          ],
                        ),
                      ),
                    Padding(
                      padding: const EdgeInsets.only(top: 8),
                      child: Row(
                        children: [
                          Expanded(
                            child: TextField(
                              controller: _input,
                              enabled: !_sending,
                              minLines: 1,
                              maxLines: 4,
                              maxLength: 500,
                              textInputAction: TextInputAction.send,
                              onSubmitted: (value) => _send(value),
                              decoration: InputDecoration(
                                hintText: l10n.chatHint,
                                border: const OutlineInputBorder(),
                                counterText: '',
                              ),
                            ),
                          ),
                          const SizedBox(width: 8),
                          IconButton.filled(
                            tooltip: l10n.chatSend,
                            onPressed:
                                _sending ? null : () => _send(_input.text),
                            icon: const Icon(Icons.send),
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
    );
  }
}

class _UserBubble extends StatelessWidget {
  const _UserBubble({required this.text});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Align(
      alignment: Alignment.centerRight,
      child: Container(
        margin: const EdgeInsets.only(top: 8, left: 40),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
        decoration: BoxDecoration(
          color: AppTheme.primary,
          borderRadius: BorderRadius.circular(AppTheme.radius),
        ),
        child: Text(text, style: const TextStyle(color: Colors.white)),
      ),
    );
  }
}

class _AssistantBubble extends StatelessWidget {
  const _AssistantBubble({
    required this.text,
    required this.products,
    required this.actions,
    required this.onAdd,
    required this.onAction,
  });

  final String text;
  final List<ChatProduct> products;
  final List<String> actions;
  final ValueChanged<ChatProduct> onAdd;
  final ValueChanged<String> onAction;

  @override
  Widget build(BuildContext context) {
    final AppLocalizations l10n = AppLocalizations.of(context);
    return Align(
      alignment: Alignment.centerLeft,
      child: Container(
        margin: const EdgeInsets.only(top: 8, right: 24),
        padding: const EdgeInsets.all(10),
        decoration: BoxDecoration(
          color: AppTheme.primaryLight,
          borderRadius: BorderRadius.circular(AppTheme.radius),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(text),
            if (products.isNotEmpty) ...[
              const SizedBox(height: 8),
              ...products.map((product) => Card(
                    margin: const EdgeInsets.only(bottom: 6),
                    child: InkWell(
                      onTap: () =>
                          context.go('${AppRoutes.products}/${product.id}'),
                      child: Padding(
                        padding: const EdgeInsets.all(10),
                        child: Row(
                          children: [
                            Expanded(
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(
                                    product.name,
                                    style: const TextStyle(
                                        fontWeight: FontWeight.w700),
                                  ),
                                  Text(
                                    '৳${product.price.toStringAsFixed(2)}',
                                    style: const TextStyle(
                                      color: AppTheme.primary,
                                      fontWeight: FontWeight.w700,
                                    ),
                                  ),
                                ],
                              ),
                            ),
                            const SizedBox(width: 8),
                            ElevatedButton(
                              onPressed: product.stock > 0
                                  ? () => onAdd(product)
                                  : null,
                              child: Text(product.stock > 0
                                  ? l10n.addToCart
                                  : l10n.chatOutOfStock),
                            ),
                          ],
                        ),
                      ),
                    ),
                  )),
            ],
            if (actions.isNotEmpty) ...[
              const SizedBox(height: 4),
              Wrap(
                spacing: 8,
                runSpacing: 4,
                children: actions.map((action) {
                  final String label = switch (action) {
                    'view_products' => l10n.chatViewProducts,
                    'view_orders' => l10n.chatViewOrders,
                    'retry' => l10n.chatTryAgain,
                    'add_to_cart' => l10n.chatAddToCartAction,
                    _ => action,
                  };
                  return ActionChip(
                    label: Text(label),
                    onPressed: () => onAction(action),
                  );
                }).toList(),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _TypingBubble extends StatelessWidget {
  const _TypingBubble({required this.text});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Align(
      alignment: Alignment.centerLeft,
      child: Container(
        margin: const EdgeInsets.only(top: 8),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
        decoration: BoxDecoration(
          color: AppTheme.primaryLight,
          borderRadius: BorderRadius.circular(AppTheme.radius),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            const SizedBox(
              width: 14,
              height: 14,
              child: CircularProgressIndicator(strokeWidth: 2),
            ),
            const SizedBox(width: 8),
            Text(text),
          ],
        ),
      ),
    );
  }
}
