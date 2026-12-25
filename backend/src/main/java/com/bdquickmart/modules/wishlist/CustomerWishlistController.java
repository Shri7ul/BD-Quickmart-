package com.bdquickmart.modules.wishlist;

import com.bdquickmart.common.api.ApiResponse;
import com.bdquickmart.common.api.ApiResponses;
import com.bdquickmart.modules.wishlist.dto.AddWishlistRequest;
import com.bdquickmart.modules.wishlist.dto.MoveToCartRequest;
import com.bdquickmart.modules.wishlist.dto.WishlistCartLineResponse;
import com.bdquickmart.modules.wishlist.dto.WishlistItemResponse;
import com.bdquickmart.modules.wishlist.dto.WishlistResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Customer wishlist. Every operation is scoped to the authenticated customer. */
@RestController
@RequestMapping("/api/v1/customer/wishlist")
@Tag(name = "Customer wishlist", description = "Save products and move them to cart")
public class CustomerWishlistController {

    private final WishlistService wishlistService;

    public CustomerWishlistController(WishlistService wishlistService) {
        this.wishlistService = wishlistService;
    }

    /** Idempotent add — saving the same product twice never creates duplicates. */
    @PostMapping
    public ResponseEntity<ApiResponse<WishlistItemResponse>> add(
            @Valid @RequestBody AddWishlistRequest body, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponses.success(
                wishlistService.add(currentPublicId(request), body.productPublicId()), request));
    }

    @GetMapping
    public ApiResponse<WishlistResponse> list(HttpServletRequest request) {
        return ApiResponses.success(wishlistService.list(currentPublicId(request)), request);
    }

    @DeleteMapping("/{productPublicId}")
    public ApiResponse<Void> remove(@PathVariable String productPublicId,
                                    HttpServletRequest request) {
        wishlistService.remove(currentPublicId(request), productPublicId);
        return ApiResponses.success(null, "Removed from wishlist", request);
    }

    /**
     * Returns a cart line priced and stock-checked from CURRENT data. The client
     * adds it to its local cart; {@code remove=true} (default) also clears the
     * wishlist entry for a true "move".
     */
    @PostMapping("/{productPublicId}/move-to-cart")
    public ApiResponse<WishlistCartLineResponse> moveToCart(
            @PathVariable String productPublicId,
            @Valid @RequestBody(required = false) MoveToCartRequest body,
            @RequestParam(defaultValue = "true") boolean remove,
            HttpServletRequest request) {
        int quantity = body == null ? 1 : body.quantityOrDefault();
        return ApiResponses.success(wishlistService.moveToCart(
                currentPublicId(request), productPublicId, quantity, remove), request);
    }

    private String currentPublicId(HttpServletRequest request) {
        return request.getUserPrincipal() == null ? "" : request.getUserPrincipal().getName();
    }
}
