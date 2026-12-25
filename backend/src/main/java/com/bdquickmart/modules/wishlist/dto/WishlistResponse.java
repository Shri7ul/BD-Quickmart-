package com.bdquickmart.modules.wishlist.dto;

import java.util.List;

/** A customer's whole wishlist plus counts for quick UI state decisions. */
public record WishlistResponse(
        List<WishlistItemResponse> items,
        int totalItems,
        int availableItems) {
}
