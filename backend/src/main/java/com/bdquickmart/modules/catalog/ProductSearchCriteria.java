package com.bdquickmart.modules.catalog;

import java.math.BigDecimal;

/**
 * Validated product search/list parameters shared by the customer catalog and
 * the admin product list.
 *
 * @param q             typo-tolerant free text (aliases legacy {@code search})
 * @param categoryId    optional category filter
 * @param minPrice      optional minimum effective price (inclusive)
 * @param maxPrice      optional maximum effective price (inclusive)
 * @param inStock       true = only in-stock, false = only out-of-stock, null = all
 * @param availableOnly true = only available products (customer catalog always uses true)
 * @param sort          one of relevance, price_asc, price_desc, name_asc, newest
 * @param page          zero-based page index
 * @param size          page size (1..100, default 50)
 */
public record ProductSearchCriteria(
        String q,
        Long categoryId,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        Boolean inStock,
        Boolean availableOnly,
        String sort,
        Integer page,
        Integer size) {

    public static ProductSearchCriteria of(String q, Long categoryId, BigDecimal minPrice,
                                           BigDecimal maxPrice, Boolean inStock,
                                           Boolean availableOnly, String sort, Integer page,
                                           Integer size) {
        return new ProductSearchCriteria(q, categoryId, minPrice, maxPrice, inStock,
                availableOnly, sort, page, size);
    }
}
