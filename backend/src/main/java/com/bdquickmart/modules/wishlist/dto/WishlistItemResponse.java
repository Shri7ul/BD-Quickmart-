package com.bdquickmart.modules.wishlist.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One wishlist entry with the product's CURRENT projection and a derived
 * status. Deleted/unavailable/out-of-stock products remain visible but are not
 * addable to the cart; no price or stock is snapshotted into the wishlist.
 */
public record WishlistItemResponse(
        String publicId,
        String productPublicId,
        String name,
        String description,
        String imageUrl,
        BigDecimal effectivePrice,
        boolean available,
        boolean inStock,
        int stockQuantity,
        boolean deleted,
        String status,
        Instant addedAt) {

    public static final String STATUS_AVAILABLE = "AVAILABLE";
    public static final String STATUS_OUT_OF_STOCK = "OUT_OF_STOCK";
    public static final String STATUS_UNAVAILABLE = "UNAVAILABLE";
    public static final String STATUS_DELETED = "DELETED";

    public boolean canAddToCart() {
        return STATUS_AVAILABLE.equals(status);
    }
}
