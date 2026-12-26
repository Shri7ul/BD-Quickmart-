package com.bdquickmart.modules.recommendation;

import com.bdquickmart.common.exception.ResourceNotFoundException;
import com.bdquickmart.modules.catalog.CatalogService;
import com.bdquickmart.modules.catalog.ProductEntity;
import com.bdquickmart.modules.catalog.ProductRepository;
import com.bdquickmart.modules.catalog.dto.ProductResponse;
import com.bdquickmart.modules.inventory.InventoryRepository;
import com.bdquickmart.modules.order.OrderItemRepository;
import com.bdquickmart.modules.order.OrderStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * SQL-only recommendations (no ML): frequently-bought-together, buy-again and
 * popular. Every result is re-checked against the live catalog: soft-deleted,
 * unavailable and out-of-stock products are always excluded.
 */
@Service
@Transactional(readOnly = true)
public class RecommendationService {

    private static final int FBT_LIMIT = 6;
    private static final int FBT_FALLBACK_THRESHOLD = 3;
    private static final int BUY_AGAIN_LIMIT = 10;
    private static final int POPULAR_LIMIT = 10;
    private static final Duration POPULAR_WINDOW = Duration.ofDays(30);
    private static final int CANDIDATE_POOL = 30;

    private final OrderItemRepository orderItemRepository;
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final UserRepository userRepository;
    private final CatalogService catalogService;
    private final Clock clock;

    public RecommendationService(OrderItemRepository orderItemRepository,
                                 ProductRepository productRepository,
                                 InventoryRepository inventoryRepository,
                                 UserRepository userRepository,
                                 CatalogService catalogService,
                                 Clock clock) {
        this.orderItemRepository = orderItemRepository;
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
        this.userRepository = userRepository;
        this.catalogService = catalogService;
        this.clock = clock;
    }

    // ------------------------------------------------------------------
    // 1. Frequently bought together (co-occurrence in DELIVERED orders)
    // ------------------------------------------------------------------

    public List<ProductResponse> frequentlyBoughtTogether(String productPublicId) {
        ProductEntity product = productRepository.findByPublicId(productPublicId)
                .filter(p -> p.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "publicId",
                        productPublicId));
        Set<Long> excluded = new LinkedHashSet<>();
        excluded.add(product.getId());
        List<ProductResponse> result = new ArrayList<>();

        List<Long> coOccurring = ids(orderItemRepository.findCoOccurringProductIds(
                product.getId(), OrderStatus.DELIVERED, PageRequest.of(0, CANDIDATE_POOL)));
        appendVisible(result, coOccurring, excluded, FBT_LIMIT);

        // Thin data fallback: same-category visible products, then popular products.
        if (result.size() < FBT_FALLBACK_THRESHOLD && product.getCategoryId() != null) {
            List<Long> sameCategory = productRepository
                    .findByDeletedAtIsNullAndCategoryIdOrderByNameAsc(product.getCategoryId())
                    .stream().map(ProductEntity::getId).toList();
            appendVisible(result, sameCategory, excluded, FBT_LIMIT);
        }
        if (result.size() < FBT_FALLBACK_THRESHOLD) {
            List<Long> popular = ids(orderItemRepository.findPopularProductIds(
                    OrderStatus.DELIVERED, clock.instant().minus(POPULAR_WINDOW),
                    PageRequest.of(0, CANDIDATE_POOL)));
            appendVisible(result, popular, excluded, FBT_LIMIT);
        }
        if (result.size() < FBT_FALLBACK_THRESHOLD) {
            List<Long> alphabetical = productRepository.findAllByDeletedAtIsNullOrderByNameAsc()
                    .stream().map(ProductEntity::getId).toList();
            appendVisible(result, alphabetical, excluded, FBT_LIMIT);
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 2. Buy again (the authenticated customer's own delivered items)
    // ------------------------------------------------------------------

    public List<ProductResponse> buyAgain(String customerPublicId) {
        UserEntity customer = userRepository.findByPublicId(customerPublicId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "publicId",
                        customerPublicId));
        List<Long> ids = ids(orderItemRepository.findBuyAgainProductIds(
                customer.getId(), OrderStatus.DELIVERED, PageRequest.of(0, CANDIDATE_POOL)));
        List<ProductResponse> result = new ArrayList<>();
        appendVisible(result, ids, new LinkedHashSet<>(), BUY_AGAIN_LIMIT);
        return result;
    }

    // ------------------------------------------------------------------
    // 3. Popular (last 30 days of DELIVERED orders)
    // ------------------------------------------------------------------

    public List<ProductResponse> popular() {
        Instant since = clock.instant().minus(POPULAR_WINDOW);
        List<Long> ids = ids(orderItemRepository.findPopularProductIds(
                OrderStatus.DELIVERED, since, PageRequest.of(0, CANDIDATE_POOL)));
        List<ProductResponse> result = new ArrayList<>();
        appendVisible(result, ids, new LinkedHashSet<>(), POPULAR_LIMIT);
        return result;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private void appendVisible(List<ProductResponse> result, List<Long> productIds,
                               Set<Long> excluded, int limit) {
        for (Long productId : productIds) {
            if (result.size() >= limit) {
                return;
            }
            if (!excluded.add(productId)) {
                continue;
            }
            ProductEntity product = productRepository.findById(productId).orElse(null);
            if (product == null || product.getDeletedAt() != null || !product.isAvailable()) {
                continue;
            }
            int stock = inventoryRepository.findByProductId(productId)
                    .map(i -> i.getQuantityOnHand()).orElse(0);
            if (stock <= 0) {
                continue;
            }
            result.add(catalogService.toResponse(product));
        }
    }

    private List<Long> ids(List<Object[]> rows) {
        List<Long> ids = new ArrayList<>();
        for (Object[] row : rows) {
            if (row[0] != null) {
                ids.add(((Number) row[0]).longValue());
            }
        }
        return ids;
    }
}
