package com.bdquickmart.modules.inventory.dto;

import java.time.Instant;

/**
 * One product currently in a low-stock state. Status is derived on the server:
 * OUT_OF_STOCK for zero quantity, otherwise LOW (0 < quantity <= threshold).
 */
public record LowStockItemResponse(
        String productPublicId,
        String productName,
        String sku,
        int quantityOnHand,
        int reorderThreshold,
        String status,
        boolean available,
        Instant updatedAt) {

    public static final String STATUS_LOW = "LOW";
    public static final String STATUS_OUT_OF_STOCK = "OUT_OF_STOCK";
}
