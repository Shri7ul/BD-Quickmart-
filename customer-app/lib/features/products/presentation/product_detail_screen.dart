import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

import '../../../core/localization/app_localizations.dart';
import '../../../core/network/api_client.dart';
import '../../../core/router/app_router.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/app_scaffold.dart';
import '../../cart/state/cart_controller.dart';
import '../../catalog/data/catalog_api.dart';
import '../../catalog/domain/catalog_models.dart';
import '../../wishlist/state/wishlist_controller.dart';

/// Product detail with live stock/price and add-to-cart.
class ProductDetailScreen extends StatefulWidget {
  const ProductDetailScreen({super.key, required this.publicId});

  final String publicId;

  @override
  State<ProductDetailScreen> createState() => _ProductDetailScreenState();
}

class _ProductDetailScreenState extends State<ProductDetailScreen> {
  late final CatalogApi _api;
  ProductModel? _product;
  List<ProductModel> _fbt = const [];
  String? _error;
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _api = CatalogApi(context.read<ApiClient>());
    _load();
  }

  Future<void> _load() async {
    setState(() => _loading = true);
    try {
      final product = await _api.product(widget.publicId);
      List<ProductModel> fbt = const [];
      try {
        fbt = await _api.frequentlyBoughtTogether(widget.publicId);
      } on Object {
        fbt = const [];
      }
      if (!mounted) return;
      setState(() {
        _product = product;
        _fbt = fbt;
        _error = null;
      });
    } on Object catch (error) {
      if (mounted) setState(() => _error = error.toString());
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final cart = context.watch<CartController>();
    final wishlist = context.watch<WishlistController>();
    final l10n = AppLocalizations.of(context);
    final product = _product;
    final saved = product == null ? false : wishlist.has(product.publicId);

    return AppScaffold(
      title: product?.name ?? 'Product',
      body: _loading
          ? const Center(child: CircularProgressIndicator())
          : _error != null
              ? Center(child: Text(_error!, style: const TextStyle(color: AppTheme.error)))
              : product == null
                  ? const Center(child: Text('Product not found.'))
                  : SingleChildScrollView(
                      child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        SizedBox(
                          height: 220,
                          child: product.imageUrl != null && product.imageUrl!.isNotEmpty
                              ? Image.network(product.imageUrl!, fit: BoxFit.cover,
                                  errorBuilder: (_, __, ___) => const Icon(Icons.image_not_supported, size: 80))
                              : Container(
                                  color: AppTheme.primaryLight,
                                  child: const Icon(Icons.shopping_bag_outlined,
                                      size: 80, color: AppTheme.primary),
                                ),
                        ),
                        const SizedBox(height: 16),
                        Text(product.name, style: Theme.of(context).textTheme.headlineSmall),
                        if (product.categoryName != null)
                          Text(product.categoryName!, style: const TextStyle(color: AppTheme.textSecondary)),
                        const SizedBox(height: 8),
                        Text('৳${product.effectivePrice.toStringAsFixed(2)}',
                            style: Theme.of(context).textTheme.titleLarge
                                ?.copyWith(color: AppTheme.primary)),
                        if (product.discountPrice != null)
                          Text('Regular: ৳${product.basePrice.toStringAsFixed(2)}',
                              style: const TextStyle(
                                  decoration: TextDecoration.lineThrough,
                                  color: AppTheme.textSecondary)),
                        const SizedBox(height: 12),
                        Text(product.description ?? 'No description provided.'),
                        const SizedBox(height: 12),
                        Text(product.inStock
                            ? 'In stock: ${product.stockQuantity}'
                            : 'Out of stock',
                            style: TextStyle(
                                color: product.inStock ? AppTheme.success : AppTheme.error,
                                fontWeight: FontWeight.w700)),
                        const SizedBox(height: 16),
                        ElevatedButton.icon(
                          icon: const Icon(Icons.add_shopping_cart),
                          label: Text(product.inStock
                              ? 'Add to cart (${cart.itemCount} items)'
                              : 'Currently unavailable'),
                          onPressed: product.inStock
                              ? () async {
                                  await cart.add(product);
                                  if (!context.mounted) return;
                                  ScaffoldMessenger.of(context).showSnackBar(
                                    const SnackBar(content: Text('Added to cart')),
                                  );
                                }
                              : null,
                        ),
                        const SizedBox(height: 8),
                        Row(
                          children: [
                            Expanded(
                              child: OutlinedButton.icon(
                                icon: Icon(saved
                                    ? Icons.favorite
                                    : Icons.favorite_border),
                                label: Text(saved
                                    ? 'Saved to wishlist'
                                    : 'Save to wishlist'),
                                onPressed: () async {
                                  try {
                                    final nowSaved = await wishlist
                                        .toggle(product.publicId);
                                    if (!context.mounted) return;
                                    ScaffoldMessenger.of(context).showSnackBar(
                                      SnackBar(
                                        content: Text(nowSaved
                                            ? 'Saved to wishlist'
                                            : 'Removed from wishlist'),
                                      ),
                                    );
                                  } on Object catch (error) {
                                    if (!context.mounted) return;
                                    ScaffoldMessenger.of(context).showSnackBar(
                                      SnackBar(
                                        content: Text(
                                            'Wishlist update failed: $error'),
                                      ),
                                    );
                                  }
                                },
                              ),
                            ),
                            const SizedBox(width: 8),
                            Expanded(
                              child: OutlinedButton.icon(
                                icon: const Icon(Icons.shopping_cart),
                                label: const Text('Go to cart'),
                                onPressed: () => context.go(AppRoutes.cart),
                              ),
                            ),
                          ],
                        ),
                        if (_fbt.isNotEmpty) ...[
                          const SizedBox(height: 20),
                          Text(l10n.frequentlyBoughtTogether,
                              style: Theme.of(context).textTheme.titleMedium),
                          const SizedBox(height: 8),
                          SizedBox(
                            height: 150,
                            child: ListView.separated(
                              scrollDirection: Axis.horizontal,
                              itemCount: _fbt.length,
                              separatorBuilder: (_, __) =>
                                  const SizedBox(width: 10),
                              itemBuilder: (context, index) {
                                final ProductModel item = _fbt[index];
                                return SizedBox(
                                  width: 150,
                                  child: Card(
                                    clipBehavior: Clip.antiAlias,
                                    child: InkWell(
                                      onTap: () => context.go(
                                          '${AppRoutes.products}/${item.publicId}'),
                                      child: Padding(
                                        padding: const EdgeInsets.all(10),
                                        child: Column(
                                          crossAxisAlignment:
                                              CrossAxisAlignment.start,
                                          children: [
                                            Text(item.name,
                                                maxLines: 1,
                                                overflow:
                                                    TextOverflow.ellipsis,
                                                style: const TextStyle(
                                                    fontWeight:
                                                        FontWeight.w700)),
                                            Text(
                                                '৳${item.effectivePrice.toStringAsFixed(2)}',
                                                style: const TextStyle(
                                                    color: AppTheme.primary,
                                                    fontWeight:
                                                        FontWeight.w700)),
                                            const Spacer(),
                                            SizedBox(
                                              width: double.infinity,
                                              child: ElevatedButton(
                                                onPressed: item.inStock
                                                    ? () async {
                                                        await cart.add(item);
                                                        if (!context.mounted) {
                                                          return;
                                                        }
                                                        ScaffoldMessenger.of(
                                                                context)
                                                            .showSnackBar(
                                                          SnackBar(
                                                            content: Text(
                                                                l10n
                                                                    .chatAddedToCart),
                                                          ),
                                                        );
                                                      }
                                                    : null,
                                                child: Text(l10n.addToCart),
                                              ),
                                            ),
                                          ],
                                        ),
                                      ),
                                    ),
                                  ),
                                );
                              },
                            ),
                          ),
                        ],
                      ],
                    ),
                    ),
    );
  }
}
