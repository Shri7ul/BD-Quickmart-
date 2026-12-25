package com.bdquickmart.modules.inventory.dto;

import java.util.List;

/** Low-stock report with counts that stay visible regardless of the active filter. */
public record LowStockResponse(
        List<LowStockItemResponse> items,
        int totalItems,
        int lowCount,
        int outOfStockCount) {
}
