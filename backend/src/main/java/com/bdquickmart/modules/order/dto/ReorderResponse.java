package com.bdquickmart.modules.order.dto;

import java.util.List;

/**
 * Reorder preview. Every item is evaluated from current catalogue and inventory
 * state, so a successful preview is NOT a price quote — checkout remains the
 * authoritative pricing step and re-checks stock in its own transaction.
 */
public record ReorderResponse(
        String sourceOrderPublicId,
        int totalItems,
        int reorderableItems,
        List<ReorderItemResponse> items) {
}
