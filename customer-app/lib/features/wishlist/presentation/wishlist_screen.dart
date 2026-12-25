import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

import '../../../core/network/api_client.dart';
import '../../../core/router/app_router.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/app_scaffold.dart';
import '../../../core/widgets/customer_nav.dart';
import '../../cart/state/cart_controller.dart';
import '../data/wishlist_api.dart';
import '../domain/wishlist_models.dart';
import '../state/wishlist_controller.dart';

/// Phase 2 M2.2: persistent wishlist with current-state feedback and a
/// server-validated "move to cart" action.
class WishlistScreen extends StatefulWidget {
  const WishlistScreen({super.key});

  @override
  State<WishlistScreen> createState() => _WishlistScreenState();
}

class _WishlistScreenState extends State<WishlistScreen> {
  late final WishlistApi _api;
  WishlistModel _wishlist = WishlistModel(
    items: const <WishlistItemModel>[],
    totalItems: 0,
    availableItems: 0,
  );
  bool _loading = true;
  String? _error;
  final Set<String> _busy = <String>{};

  @override
  void initState() {
    super.initState();
    _api = WishlistApi(context.read<ApiClient>());
    _load();
  }

  Future<void> _load() async {
    setState(() => _loading = true);
    try {
      final wishlist = await _api.list();
      if (!mounted) return;
      setState(() {
        _wishlist = wishlist;
        _error = null;
      });
      // Keep the heart icons on product cards in sync with the server.
      await context.read<WishlistController>().load();
    } on Object catch (error) {
      if (!mounted) return;
      setState(() => _error = error.toString());
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _moveToCart(WishlistItemModel item) async {
    final cart = context.read<CartController>();
    setState(() => _busy.add(item.productPublicId));
    try {
      final line = await _api.moveToCart(item.productPublicId);
      await cart.add(line.product, quantity: line.quantity);
      if (!mounted) return;
      setState(() => _busy.remove(item.productPublicId));
      await _load();
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Moved ${item.name} to cart (${line.quantity})')),
      );
    } on Object catch (error) {
      if (!mounted) return;
      setState(() => _busy.remove(item.productPublicId));
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not move to cart: $error')),
      );
    }
  }

  Future<void> _remove(WishlistItemModel item) async {
    setState(() => _busy.add(item.productPublicId));
    try {
      await _api.remove(item.productPublicId);
      if (!mounted) return;
      setState(() => _busy.remove(item.productPublicId));
      await _load();
    } on Object catch (error) {
      if (!mounted) return;
      setState(() => _busy.remove(item.productPublicId));
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not remove item: $error')),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    return AppScaffold(
      title: 'Wishlist',
      bottomNavigationBar: const CustomerNav(current: AppRoutes.wishlist),
      body: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          children: [
            Text(
              '${_wishlist.totalItems} saved · ${_wishlist.availableItems} available',
              style: Theme.of(context).textTheme.titleMedium,
            ),
            const SizedBox(height: 12),
            if (_loading)
              const Padding(
                padding: EdgeInsets.all(48),
                child: Center(child: CircularProgressIndicator()),
              ),
            if (_error != null)
              Padding(
                padding: const EdgeInsets.all(16),
                child: ErrorState(message: _error!, onRetry: _load),
              ),
            if (!_loading && _error == null && _wishlist.isEmpty)
              EmptyState(
                message: 'Your wishlist is empty. Save products to see them here.',
                icon: Icons.favorite_border,
                action: ElevatedButton(
                  onPressed: () => context.go(AppRoutes.products),
                  child: const Text('Browse products'),
                ),
              ),
            if (!_loading && _error == null && !_wishlist.isEmpty)
              ..._wishlist.items.map(_buildItem),
          ],
        ),
      ),
    );
  }

  Widget _buildItem(WishlistItemModel item) {
    final bool busy = _busy.contains(item.productPublicId);
    final Color statusColor = switch (item.status) {
      WishlistItemModel.statusAvailable => AppTheme.success,
      WishlistItemModel.statusOutOfStock => AppTheme.error,
      _ => AppTheme.textSecondary,
    };
    return Card(
      margin: const EdgeInsets.only(bottom: 12),
      child: Padding(
        padding: const EdgeInsets.all(12),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            ClipRRect(
              borderRadius: BorderRadius.circular(8),
              child: SizedBox(
                width: 72,
                height: 72,
                child: item.imageUrl != null && item.imageUrl!.isNotEmpty
                    ? Image.network(
                        item.imageUrl!,
                        fit: BoxFit.cover,
                        errorBuilder: (_, __, ___) =>
                            const Icon(Icons.image_not_supported),
                      )
                    : Container(
                        color: AppTheme.primaryLight,
                        child: const Icon(Icons.shopping_bag_outlined,
                            color: AppTheme.primary),
                      ),
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(item.name,
                      style: const TextStyle(fontWeight: FontWeight.w700)),
                  const SizedBox(height: 4),
                  Text('৳${item.effectivePrice.toStringAsFixed(2)}',
                      style: const TextStyle(
                          color: AppTheme.primary, fontWeight: FontWeight.w700)),
                  const SizedBox(height: 4),
                  Text(item.statusLabel,
                      style: TextStyle(color: statusColor, fontSize: 12)),
                  Text('Saved ${item.formattedAddedAt}',
                      style: const TextStyle(
                          fontSize: 11, color: AppTheme.textSecondary)),
                  const SizedBox(height: 8),
                  Row(
                    children: [
                      Expanded(
                        child: ElevatedButton.icon(
                          icon: const Icon(Icons.shopping_cart, size: 16),
                          label: Text(item.canAddToCart
                              ? 'Move to cart'
                              : 'Unavailable'),
                          onPressed: item.canAddToCart && !busy
                              ? () => _moveToCart(item)
                              : null,
                        ),
                      ),
                      const SizedBox(width: 8),
                      IconButton(
                        tooltip: 'Remove from wishlist',
                        icon: const Icon(Icons.delete_outline),
                        onPressed: busy ? null : () => _remove(item),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
