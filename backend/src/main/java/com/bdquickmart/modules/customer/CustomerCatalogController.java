package com.bdquickmart.modules.customer;

import com.bdquickmart.common.api.ApiResponse;
import com.bdquickmart.common.api.ApiResponses;
import com.bdquickmart.modules.catalog.CatalogService;
import com.bdquickmart.modules.catalog.ProductSearchCriteria;
import com.bdquickmart.modules.catalog.ProductSearchService;
import com.bdquickmart.modules.catalog.dto.CategoryResponse;
import com.bdquickmart.modules.catalog.dto.ProductResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Customer-facing catalogue. Only live, available products are exposed; stock is
 * reported, not filtered (unless the optional {@code inStock} filter is used).
 * Search, price/stock filters and sorting are all executed by the backend
 * ({@link ProductSearchService}).
 */
@RestController
@RequestMapping("/api/v1/customer")
@Tag(name = "Customer catalog", description = "Browse categories and products")
public class CustomerCatalogController {

    private final CatalogService catalogService;
    private final ProductSearchService productSearchService;

    public CustomerCatalogController(CatalogService catalogService,
                                     ProductSearchService productSearchService) {
        this.catalogService = catalogService;
        this.productSearchService = productSearchService;
    }

    @GetMapping("/categories")
    public ApiResponse<List<CategoryResponse>> categories(HttpServletRequest request) {
        return ApiResponses.success(catalogService.listCategories(true), request);
    }

    @GetMapping("/products")
    public ApiResponse<List<ProductResponse>> products(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) Boolean inStock,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            HttpServletRequest request) {
        String effectiveQ = (q != null && !q.isBlank()) ? q : search;
        return ApiResponses.success(productSearchService.search(ProductSearchCriteria.of(
                effectiveQ, categoryId, minPrice, maxPrice, inStock, Boolean.TRUE,
                sort, page, size)), request);
    }

    @GetMapping("/products/suggest")
    public ApiResponse<List<String>> suggest(@RequestParam(required = false) String q,
                                             HttpServletRequest request) {
        return ApiResponses.success(productSearchService.suggest(q), request);
    }

    @GetMapping("/products/{publicId}")
    public ApiResponse<ProductResponse> product(@PathVariable String publicId,
                                                 HttpServletRequest request) {
        return ApiResponses.success(catalogService.getProduct(publicId), request);
    }
}
