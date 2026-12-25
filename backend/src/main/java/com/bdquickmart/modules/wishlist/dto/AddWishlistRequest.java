package com.bdquickmart.modules.wishlist.dto;

import jakarta.validation.constraints.NotBlank;

/** Request to save a product to the current customer's wishlist. */
public record AddWishlistRequest(
        @NotBlank(message = "productPublicId is required") String productPublicId) {
}
