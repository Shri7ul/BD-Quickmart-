package com.bdquickmart.modules.ai.dto;

import java.math.BigDecimal;

/**
 * Product card returned by the chatbot. {@code id} is the product
 * {@code publicId} used by the rest of the customer API; price is the current
 * effective price taken from a live tool lookup (never from the model).
 */
public record ChatProduct(
        String id,
        String name,
        BigDecimal price,
        int stock,
        String imageUrl) {
}
