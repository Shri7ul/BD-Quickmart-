package com.bdquickmart.modules.wishlist.dto;

import com.bdquickmart.modules.catalog.dto.ProductResponse;
import java.math.BigDecimal;

/**
 * A validated cart line derived from CURRENT catalogue/inventory data. The
 * backend has no server-side cart, so the client adds this line to its local
 * cart; final pricing and stock checks still happen at checkout.
 */
public record WishlistCartLineResponse(
        ProductResponse product,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal,
        int stockQuantity) {
}
