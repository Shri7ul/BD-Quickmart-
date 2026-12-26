package com.bdquickmart.modules.customer;

import com.bdquickmart.common.api.ApiResponse;
import com.bdquickmart.common.api.ApiResponses;
import com.bdquickmart.modules.catalog.dto.ProductResponse;
import com.bdquickmart.modules.recommendation.RecommendationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * SQL-only recommendations for the authenticated customer. Ownership is taken
 * from the JWT principal, never from a request parameter.
 */
@RestController
@RequestMapping("/api/v1/customer")
@Tag(name = "Customer recommendations", description = "Buy again, popular and frequently bought together")
public class CustomerRecommendationController {

    private final RecommendationService recommendationService;

    public CustomerRecommendationController(RecommendationService recommendationService) {
        this.recommendationService = recommendationService;
    }

    @GetMapping("/products/{publicId}/frequently-bought-together")
    public ApiResponse<List<ProductResponse>> frequentlyBoughtTogether(
            @PathVariable String publicId, HttpServletRequest request) {
        return ApiResponses.success(recommendationService.frequentlyBoughtTogether(publicId),
                request);
    }

    @GetMapping("/recommendations/buy-again")
    public ApiResponse<List<ProductResponse>> buyAgain(HttpServletRequest request) {
        String customerPublicId = request.getUserPrincipal() == null
                ? "" : request.getUserPrincipal().getName();
        return ApiResponses.success(recommendationService.buyAgain(customerPublicId), request);
    }

    @GetMapping("/products/popular")
    public ApiResponse<List<ProductResponse>> popular(HttpServletRequest request) {
        return ApiResponses.success(recommendationService.popular(), request);
    }
}
