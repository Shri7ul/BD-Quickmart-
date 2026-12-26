import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:provider/provider.dart';

import '../../../core/localization/app_localizations.dart';
import '../../../core/network/api_client.dart';
import '../../../core/router/app_router.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/app_scaffold.dart';
import '../../../core/widgets/customer_nav.dart';
import '../../catalog/data/catalog_api.dart';
import '../../catalog/domain/catalog_models.dart';
import '../../home/presentation/home_screen.dart';

/// Full product catalogue. Search (typo-tolerant, Bangla/Banglish), category,
/// price range, in-stock filter and sorting are all executed by the backend;
/// the app only sends query parameters and renders the response.
class ProductsScreen extends StatefulWidget {
  const ProductsScreen({super.key});

  @override
  State<ProductsScreen> createState() => _ProductsScreenState();
}

class _ProductsScreenState extends State<ProductsScreen> {
  late final CatalogApi _api;
  final TextEditingController _searchController = TextEditingController();
  final TextEditingController _minPriceController = TextEditingController();
  final TextEditingController _maxPriceController = TextEditingController();
  Timer? _debounce;
  List<CategoryModel> _categories = const [];
  List<ProductModel> _products = const [];
  List<String> _suggestions = const [];
  int? _categoryId;
  String _search = '';
  String _sort = '';
  bool _inStockOnly = false;
  bool _loading = true;
  String? _error;

  @override
  void initState() {
    super.initState();
    _api = CatalogApi(context.read<ApiClient>());
    _load();
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _searchController.dispose();
    _minPriceController.dispose();
    _maxPriceController.dispose();
    super.dispose();
  }

  double? _parsePrice(TextEditingController controller) {
    final String text = controller.text.trim();
    if (text.isEmpty) return null;
    return double.tryParse(text);
  }

  Future<void> _load() async {
    setState(() => _loading = true);
    try {
      final List<CategoryModel> categories = await _api.categories();
      final List<ProductModel> products = await _api.products(
        search: _search,
        categoryId: _categoryId,
        minPrice: _parsePrice(_minPriceController),
        maxPrice: _parsePrice(_maxPriceController),
        inStock: _inStockOnly ? true : null,
        sort: _sort.isEmpty ? null : _sort,
      );
      if (!mounted) return;
      setState(() {
        _categories = categories;
        _products = products;
        _error = null;
      });
    } on Object catch (error) {
      if (!mounted) return;
      setState(() => _error = error.toString());
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  /// Debounced search suggestions (300 ms) while the user types.
  void _onSearchChanged(String value) {
    _search = value;
    _debounce?.cancel();
    if (value.trim().length < 2) {
      if (_suggestions.isNotEmpty) setState(() => _suggestions = const []);
      return;
    }
    _debounce = Timer(const Duration(milliseconds: 300), () async {
      try {
        final List<String> suggestions = await _api.suggest(value);
        if (!mounted) return;
        setState(() => _suggestions = suggestions);
      } on Object {
        // Suggestions are best-effort; search still works without them.
      }
    });
  }

  void _applySuggestion(String suggestion) {
    _debounce?.cancel();
    _searchController.text = suggestion;
    _searchController.selection =
        TextSelection.fromPosition(TextPosition(offset: suggestion.length));
    setState(() {
      _search = suggestion;
      _suggestions = const [];
    });
    _load();
  }

  void _applySearch() {
    _debounce?.cancel();
    setState(() => _suggestions = const []);
    _load();
  }

  @override
  Widget build(BuildContext context) {
    final AppLocalizations l10n = AppLocalizations.of(context);
    return AppScaffold(
      title: l10n.navProducts,
      bottomNavigationBar: const CustomerNav(current: AppRoutes.products),
      body: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          children: [
            TextField(
              controller: _searchController,
              textInputAction: TextInputAction.search,
              onChanged: _onSearchChanged,
              onSubmitted: (_) => _applySearch(),
              decoration: InputDecoration(
                hintText: l10n.homeSearchHint,
                prefixIcon: const Icon(Icons.search),
                border: const OutlineInputBorder(),
              ),
            ),
            if (_suggestions.isNotEmpty) ...[
              const SizedBox(height: 4),
              Card(
                margin: EdgeInsets.zero,
                child: Column(
                  children: _suggestions
                      .map((suggestion) => ListTile(
                            dense: true,
                            leading: const Icon(Icons.search, size: 18),
                            title: Text(suggestion),
                            onTap: () => _applySuggestion(suggestion),
                          ))
                      .toList(),
                ),
              ),
            ],
            const SizedBox(height: 12),
            Row(
              children: [
                Expanded(
                  child: DropdownButtonFormField<int?>(
                    initialValue: _categoryId,
                    decoration: const InputDecoration(
                      labelText: 'Category',
                      border: OutlineInputBorder(),
                    ),
                    items: [
                      const DropdownMenuItem<int?>(
                          value: null, child: Text('All')),
                      ..._categories.map((c) => DropdownMenuItem<int?>(
                          value: c.id, child: Text(c.name))),
                    ],
                    onChanged: (value) {
                      setState(() => _categoryId = value);
                      _load();
                    },
                  ),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: DropdownButtonFormField<String>(
                    initialValue: _sort,
                    decoration: InputDecoration(
                      labelText: l10n.sortLabel,
                      border: const OutlineInputBorder(),
                    ),
                    items: [
                      DropdownMenuItem<String>(
                          value: '', child: Text(l10n.sortRelevance)),
                      DropdownMenuItem<String>(
                          value: 'name_asc', child: Text(l10n.sortNameAsc)),
                      DropdownMenuItem<String>(
                          value: 'price_asc', child: Text(l10n.sortPriceAsc)),
                      DropdownMenuItem<String>(
                          value: 'price_desc', child: Text(l10n.sortPriceDesc)),
                      DropdownMenuItem<String>(
                          value: 'newest', child: Text(l10n.sortNewest)),
                    ],
                    onChanged: (value) {
                      if (value == null) return;
                      setState(() => _sort = value);
                      _load();
                    },
                  ),
                ),
              ],
            ),
            const SizedBox(height: 12),
            Row(
              children: [
                Expanded(
                  child: TextField(
                    controller: _minPriceController,
                    keyboardType:
                        const TextInputType.numberWithOptions(decimal: true),
                    inputFormatters: [
                      FilteringTextInputFormatter.allow(RegExp(r'[0-9.]')),
                    ],
                    decoration: InputDecoration(
                      labelText: l10n.minPriceLabel,
                      border: const OutlineInputBorder(),
                    ),
                  ),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: TextField(
                    controller: _maxPriceController,
                    keyboardType:
                        const TextInputType.numberWithOptions(decimal: true),
                    inputFormatters: [
                      FilteringTextInputFormatter.allow(RegExp(r'[0-9.]')),
                    ],
                    decoration: InputDecoration(
                      labelText: l10n.maxPriceLabel,
                      border: const OutlineInputBorder(),
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Row(
              children: [
                Expanded(
                  child: FilterChip(
                    label: Text(l10n.inStockOnly),
                    selected: _inStockOnly,
                    onSelected: (selected) {
                      setState(() => _inStockOnly = selected);
                      _load();
                    },
                  ),
                ),
                ElevatedButton(
                  onPressed: _applySearch,
                  child: Text(l10n.applyFilters),
                ),
              ],
            ),
            const SizedBox(height: 16),
            if (_loading)
              const Padding(
                padding: EdgeInsets.all(32),
                child: Center(child: CircularProgressIndicator()),
              ),
            if (_error != null)
              Text(_error!, style: const TextStyle(color: AppTheme.error)),
            if (!_loading && _error == null && _products.isEmpty)
              const Padding(
                padding: EdgeInsets.all(32),
                child: Center(child: Text('No products found.')),
              ),
            if (!_loading && _products.isNotEmpty)
              GridView.builder(
                shrinkWrap: true,
                physics: const NeverScrollableScrollPhysics(),
                gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
                  crossAxisCount: 2,
                  childAspectRatio: 0.78,
                  crossAxisSpacing: 12,
                  mainAxisSpacing: 12,
                ),
                itemCount: _products.length,
                itemBuilder: (context, index) =>
                    ProductCard(product: _products[index], onAdd: _load),
              ),
          ],
        ),
      ),
    );
  }
}
