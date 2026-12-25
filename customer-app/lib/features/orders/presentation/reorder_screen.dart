import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

import '../../../core/network/api_client.dart';
import '../../../core/router/app_router.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/app_scaffold.dart';
import '../../cart/state/cart_controller.dart';
import '../data/order_api.dart';
import '../domain/order_models.dart';

/// Reorder preview for a previous order.
///
/// The backend evaluates every line against CURRENT price and stock; this
/// screen presents those results, supports partial reorder, and adds only
/// available lines to the cart. The final price is always recalculated by
/// checkout — the preview is never treated as a price quote.
class ReorderScreen extends StatefulWidget {
  const ReorderScreen({super.key, required this.publicId});

  final String publicId;

  @override
  State<ReorderScreen> createState() => _ReorderScreenState();
}

class _ReorderScreenState extends State<ReorderScreen> {
  late final OrderApi _api;
  ReorderModel? _preview;
  String? _error;
  bool _loading = true;
  bool _adding = false;

  @override
  void initState() {
    super.initState();
    _api = OrderApi(context.read<ApiClient>());
    _load();
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final preview = await _api.reorder(widget.publicId);
      if (!mounted) return;
      setState(() => _preview = preview);
    } on Object catch (error) {
      if (mounted) setState(() => _error = error.toString());
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _addAvailableToCart() async {
    final preview = _preview;
    if (preview == null || _adding) return;
    // Read the notifier before awaiting so no BuildContext is used across a gap.
    final CartController cart = context.read<CartController>();
    setState(() => _adding = true);

    int added = 0;
    for (final ReorderItemModel item in preview.items) {
      if (!item.available || item.product == null) continue;
      await cart.add(item.product!, quantity: item.suggestedQuantity);
      added++;
    }
    if (!mounted) return;
    setState(() => _adding = false);

    final int skipped = preview.totalItems - added;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      content: Text(added == 0
          ? 'No items could be reordered'
          : '$added item(s) added to cart'
              '${skipped > 0 ? ' - $skipped unavailable' : ''}'),
    ));
    if (added > 0) context.go(AppRoutes.cart);
  }

  @override
  Widget build(BuildContext context) {
    final ReorderModel? preview = _preview;
    return AppScaffold(
      title: 'Reorder items',
      body: _loading
          ? const Center(child: CircularProgressIndicator())
          : _error != null
              ? Center(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(_error!, style: const TextStyle(color: AppTheme.error),
                          textAlign: TextAlign.center),
                      const SizedBox(height: 12),
                      ElevatedButton(onPressed: _load, child: const Text('Retry')),
                    ],
                  ),
                )
              : preview == null || preview.items.isEmpty
                  ? const Center(child: Text('Nothing to reorder.'))
                  : RefreshIndicator(
                      onRefresh: _load,
                      child: ListView(
                        children: [
                          Card(
                            color: AppTheme.primaryLight,
                            child: Padding(
                              padding: const EdgeInsets.all(16),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(
                                    '${preview.reorderableItems} of ${preview.totalItems} '
                                    'item(s) can be reordered',
                                    style: Theme.of(context).textTheme.titleMedium,
                                  ),
                                  const SizedBox(height: 4),
                                  const Text(
                                    'Prices and stock are current. Checkout recalculates the total.',
                                    style: TextStyle(fontSize: 12),
                                  ),
                                ],
                              ),
                            ),
                          ),
                          const SizedBox(height: 12),
                          ...preview.items.map(_buildItem),
                          const SizedBox(height: 16),
                          FilledButton.icon(
                            onPressed: preview.reorderableItems == 0 || _adding
                                ? null
                                : _addAvailableToCart,
                            icon: _adding
                                ? const SizedBox.square(
                                    dimension: 16,
                                    child: CircularProgressIndicator(strokeWidth: 2),
                                  )
                                : const Icon(Icons.add_shopping_cart),
                            label: Text(preview.reorderableItems == 0
                                ? 'Nothing available'
                                : 'Add ${preview.reorderableItems} item(s) to cart'),
                          ),
                        ],
                      ),
                    ),
    );
  }

  Widget _buildItem(ReorderItemModel item) {
    final double? unitPrice = item.product?.effectivePrice;
    return Card(
      child: ListTile(
        leading: Icon(
          item.available ? Icons.check_circle : Icons.warning_amber,
          color: item.available ? AppTheme.success : AppTheme.error,
        ),
        title: Text(item.productName),
        subtitle: Text(item.available
            ? 'Requested ${item.requestedQuantity} - adding ${item.suggestedQuantity}'
                '${unitPrice == null ? '' : ' - ৳${unitPrice.toStringAsFixed(2)} each'}'
            : item.reasonLabel),
        trailing: item.available && item.suggestedQuantity < item.requestedQuantity
            ? const Text('Limited stock',
                style: TextStyle(fontSize: 11, color: AppTheme.error))
            : null,
      ),
    );
  }
}
