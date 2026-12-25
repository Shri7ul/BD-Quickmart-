package com.bdquickmart.modules.wishlist.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Optional body for "move to cart". A missing body defaults to one unit.
 * Quantity is clamped to CURRENT stock by the server; it is never trusted for
 * pricing, and no stock is reserved until checkout.
 */
public record MoveToCartRequest(
        @Min(value = 1, message = "quantity must be at least 1")
        @Max(value = 99, message = "quantity must be at most 99") Integer quantity) {

    public int quantityOrDefault() {
        return quantity == null ? 1 : quantity;
    }
}
