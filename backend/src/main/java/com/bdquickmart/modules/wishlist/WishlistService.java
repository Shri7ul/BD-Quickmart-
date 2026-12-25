package com.bdquickmart.modules.wishlist;

import com.bdquickmart.common.api.ApiCode;
import com.bdquickmart.common.exception.BadRequestException;
import com.bdquickmart.common.exception.BusinessException;
import com.bdquickmart.common.exception.ResourceNotFoundException;
import com.bdquickmart.modules.catalog.CatalogService;
import com.bdquickmart.modules.catalog.ProductEntity;
import com.bdquickmart.modules.catalog.ProductRepository;
import com.bdquickmart.modules.catalog.dto.ProductResponse;
import com.bdquickmart.modules.inventory.InventoryEntity;
import com.bdquickmart.modules.inventory.InventoryRepository;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRepository;
import com.bdquickmart.modules.wishlist.dto.WishlistCartLineResponse;
import com.bdquickmart.modules.wishlist.dto.WishlistItemResponse;
import com.bdquickmart.modules.wishlist.dto.WishlistResponse;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer wishlist. Entries are keyed by the authenticated user, so ownership
 * is structural: a customer can only ever read or mutate their own rows.
 *
 * <p>Only product identity is persisted. Price, availability and stock are
 * always re-read from current data on list and on move-to-cart; nothing here
 * reserves stock or creates an order. Checkout remains the single authority.
 */
@Service
@Transactional(readOnly = true)
public class WishlistService {

    private final WishlistRepository wishlistRepository;
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final UserRepository userRepository;
    private final CatalogService catalogService;
    private final Clock clock;

    public WishlistService(WishlistRepository wishlistRepository,
                           ProductRepository productRepository,
                           InventoryRepository inventoryRepository,
                           UserRepository userRepository,
                           CatalogService catalogService,
                           Clock clock) {
        this.wishlistRepository = wishlistRepository;
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
        this.userRepository = userRepository;
        this.catalogService = catalogService;
        this.clock = clock;
    }

    /** Idempotent save: an existing entry is returned unchanged, never duplicated. */
    @Transactional
    public WishlistItemResponse add(String customerPublicId, String productPublicId) {
        UserEntity customer = requireCustomer(customerPublicId);
        ProductEntity product = findProductAnyState(productPublicId);
        if (product.getDeletedAt() != null) {
            throw new ResourceNotFoundException("Product", "publicId", productPublicId);
        }
        if (!product.isAvailable()) {
            throw new BusinessException(ApiCode.UNPROCESSABLE_ENTITY,
                    "This product is currently unavailable");
        }
        return wishlistRepository.findByUserIdAndProductId(customer.getId(), product.getId())
                .map(existing -> toItemResponse(existing, product, readStock(product.getId())))
                .orElseGet(() -> {
                    WishlistEntity saved = wishlistRepository.save(new WishlistEntity(
                            UUID.randomUUID().toString(), customer.getId(), product.getId(),
                            clock.instant()));
                    return toItemResponse(saved, product, readStock(product.getId()));
                });
    }

    @Transactional
    public void remove(String customerPublicId, String productPublicId) {
        UserEntity customer = requireCustomer(customerPublicId);
        ProductEntity product = findProductAnyState(productPublicId);
        WishlistEntity entry = wishlistRepository
                .findByUserIdAndProductId(customer.getId(), product.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Wishlist item", "productPublicId", productPublicId));
        wishlistRepository.delete(entry);
    }

    /** Current-state view; deleted/unavailable/out-of-stock entries stay visible. */
    public WishlistResponse list(String customerPublicId) {
        UserEntity customer = requireCustomer(customerPublicId);
        List<WishlistItemResponse> items = wishlistRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId()).stream()
                .map(entry -> productRepository.findById(entry.getProductId())
                        .map(product -> toItemResponse(entry, product, readStock(product.getId()))))
                .filter(java.util.Optional::isPresent)
                .map(java.util.Optional::get)
                .toList();
        long available = items.stream().filter(WishlistItemResponse::canAddToCart).count();
        return new WishlistResponse(items, items.size(), (int) available);
    }

    /**
     * Validates a wishlist item for cart addition using CURRENT availability and
     * stock, clamps the quantity to stock, and optionally removes the entry
     * (a true "move"). No stock is deducted and no order is created here.
     */
    @Transactional
    public WishlistCartLineResponse moveToCart(String customerPublicId,
                                               String productPublicId,
                                               int requestedQuantity,
                                               boolean removeFromWishlist) {
        if (requestedQuantity < 1) {
            throw new BadRequestException("quantity must be at least 1");
        }
        UserEntity customer = requireCustomer(customerPublicId);
        ProductEntity product = findProductAnyState(productPublicId);
        WishlistEntity entry = wishlistRepository
                .findByUserIdAndProductId(customer.getId(), product.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Wishlist item", "productPublicId", productPublicId));

        if (product.getDeletedAt() != null) {
            throw new BusinessException(ApiCode.UNPROCESSABLE_ENTITY,
                    "This product is no longer available");
        }
        if (!product.isAvailable()) {
            throw new BusinessException(ApiCode.UNPROCESSABLE_ENTITY,
                    "This product is currently unavailable");
        }
        int stock = readStock(product.getId());
        if (stock <= 0) {
            throw new BusinessException(ApiCode.UNPROCESSABLE_ENTITY,
                    "This product is out of stock");
        }

        int quantity = Math.min(requestedQuantity, stock);
        ProductResponse current = catalogService.toResponse(product);
        BigDecimal unitPrice = current.effectivePrice();
        WishlistCartLineResponse line = new WishlistCartLineResponse(
                current, quantity, unitPrice,
                unitPrice.multiply(BigDecimal.valueOf(quantity)), stock);
        if (removeFromWishlist) {
            wishlistRepository.delete(entry);
        }
        return line;
    }

    private UserEntity requireCustomer(String publicId) {
        return userRepository.findByPublicId(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "publicId", publicId));
    }

    /** Includes soft-deleted products so entries can still be listed and removed. */
    private ProductEntity findProductAnyState(String publicId) {
        return productRepository.findByPublicId(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "publicId", publicId));
    }

    private int readStock(Long productId) {
        return inventoryRepository.findByProductId(productId)
                .map(InventoryEntity::getQuantityOnHand).orElse(0);
    }

    private WishlistItemResponse toItemResponse(WishlistEntity entry,
                                                ProductEntity product,
                                                int stock) {
        boolean deleted = product.getDeletedAt() != null;
        boolean available = !deleted && product.isAvailable();
        boolean inStock = available && stock > 0;
        String status = deleted ? WishlistItemResponse.STATUS_DELETED
                : !product.isAvailable() ? WishlistItemResponse.STATUS_UNAVAILABLE
                : stock <= 0 ? WishlistItemResponse.STATUS_OUT_OF_STOCK
                : WishlistItemResponse.STATUS_AVAILABLE;
        return new WishlistItemResponse(
                entry.getPublicId(), product.getPublicId(), product.getName(),
                product.getDescription(), product.getImageUrl(), product.effectivePrice(),
                available, inStock, stock, deleted, status, entry.getCreatedAt());
    }
}
