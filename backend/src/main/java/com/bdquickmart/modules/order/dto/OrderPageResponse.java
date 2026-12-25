package com.bdquickmart.modules.order.dto;

import java.util.List;

/**
 * Read-only page of a customer's order history. Added alongside the existing
 * {@code GET /customer/orders} list so older clients keep working unchanged.
 */
public record OrderPageResponse(
        List<OrderResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last) {
}
