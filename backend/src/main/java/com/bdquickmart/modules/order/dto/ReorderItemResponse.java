package com.bdquickmart.modules.order.dto;

import com.bdquickmart.modules.catalog.dto.ProductResponse;

/**
 * One line of a previous order projected against CURRENT catalogue and stock.
 *
 * <p>{@code product} is the live server-side projection (current prices and
 * stock); historical prices are deliberately never reused. It is null only
 * when the product no longer exists or was soft-deleted. {@code suggestedQuantity}
 * is clamped to current stock and is 0 when the line cannot be reordered.
 */
public record ReorderItemResponse(
        String productPublicId,
        String productName,
        int requestedQuantity,
        int suggestedQuantity,
        boolean available,
        String reason,
        ProductResponse product) {

    public static final String REASON_REMOVED = "PRODUCT_REMOVED";
    public static final String REASON_UNAVAILABLE = "PRODUCT_UNAVAILABLE";
    public static final String REASON_OUT_OF_STOCK = "OUT_OF_STOCK";
}
