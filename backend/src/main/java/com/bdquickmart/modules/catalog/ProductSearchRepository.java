package com.bdquickmart.modules.catalog;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import javax.sql.DataSource;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL-specific search queries using pg_trgm ({@code ILIKE}, {@code %}
 * similarity operator and {@code similarity()} ranking) so the GIN trigram
 * indexes created in V5 are used. Every value is bound as a named parameter;
 * the only SQL fragments appended are static strings chosen from the
 * {@link ProductSort} whitelist.
 */
@Repository
public class ProductSearchRepository {

    private final EntityManager entityManager;
    private final DataSource dataSource;
    private volatile Boolean postgres;

    public ProductSearchRepository(EntityManager entityManager, DataSource dataSource) {
        this.entityManager = entityManager;
        this.dataSource = dataSource;
    }

    /** Detects PostgreSQL lazily (never at construction: the app must boot without a DB). */
    public boolean isPostgres() {
        Boolean cached = postgres;
        if (cached != null) {
            return cached;
        }
        try (Connection connection = dataSource.getConnection()) {
            boolean detected = connection.getMetaData().getDatabaseProductName()
                    .toLowerCase(Locale.ROOT).contains("postgres");
            postgres = detected;
            return detected;
        } catch (SQLException ex) {
            return false;
        }
    }

    public List<ProductEntity> search(ProductSearchCriteria criteria, List<String> terms,
                                      ProductSort sort, int page, int size) {
        StringBuilder sql = new StringBuilder(
                "SELECT p.* FROM products p LEFT JOIN inventory i ON i.product_id = p.id "
                        + "WHERE p.deleted_at IS NULL");
        appendCommonFilters(sql, criteria);
        appendTermFilters(sql, terms);
        sql.append(orderBy(sort, terms));
        Query query = entityManager.createNativeQuery(sql.toString(), ProductEntity.class);
        bindCommonFilters(query, criteria);
        bindTermFilters(query, terms);
        if (sort == ProductSort.RELEVANCE && !terms.isEmpty()) {
            query.setParameter("rankQ", TrigramSimilarity.normalize(criteria.q()));
        }
        query.setFirstResult(page * size);
        query.setMaxResults(size);
        @SuppressWarnings("unchecked")
        List<ProductEntity> result = query.getResultList();
        return result;
    }

    public List<String> suggest(List<String> terms, int limit) {
        if (terms.isEmpty()) {
            return List.of();
        }
        StringBuilder sql = new StringBuilder(
                "SELECT p.name FROM products p WHERE p.deleted_at IS NULL AND p.is_available = TRUE");
        appendTermFilters(sql, terms);
        sql.append(" ORDER BY GREATEST(COALESCE(similarity(p.name, :rankQ), 0), "
                + "COALESCE(similarity(p.name_bn, :rankQ), 0)) DESC, p.name ASC");
        Query query = entityManager.createNativeQuery(sql.toString());
        bindTermFilters(query, terms);
        query.setParameter("rankQ", terms.get(0));
        query.setMaxResults(limit);
        @SuppressWarnings("unchecked")
        List<Object> rows = query.getResultList();
        return rows.stream().map(String::valueOf).distinct().limit(limit).toList();
    }

    private void appendCommonFilters(StringBuilder sql, ProductSearchCriteria criteria) {
        if (Boolean.TRUE.equals(criteria.availableOnly())) {
            sql.append(" AND p.is_available = TRUE");
        } else if (Boolean.FALSE.equals(criteria.availableOnly())) {
            sql.append(" AND p.is_available = FALSE");
        }
        if (criteria.categoryId() != null) {
            sql.append(" AND p.category_id = :categoryId");
        }
        if (criteria.minPrice() != null) {
            sql.append(" AND COALESCE(p.discount_price, p.base_price) >= :minPrice");
        }
        if (criteria.maxPrice() != null) {
            sql.append(" AND COALESCE(p.discount_price, p.base_price) <= :maxPrice");
        }
        if (Boolean.TRUE.equals(criteria.inStock())) {
            sql.append(" AND COALESCE(i.quantity_on_hand, 0) > 0");
        } else if (Boolean.FALSE.equals(criteria.inStock())) {
            sql.append(" AND COALESCE(i.quantity_on_hand, 0) <= 0");
        }
    }

    private void bindCommonFilters(Query query, ProductSearchCriteria criteria) {
        if (criteria.categoryId() != null) {
            query.setParameter("categoryId", criteria.categoryId());
        }
        if (criteria.minPrice() != null) {
            query.setParameter("minPrice", criteria.minPrice());
        }
        if (criteria.maxPrice() != null) {
            query.setParameter("maxPrice", criteria.maxPrice());
        }
    }

    private void appendTermFilters(StringBuilder sql, List<String> terms) {
        if (terms.isEmpty()) {
            return;
        }
        sql.append(" AND (");
        for (int i = 0; i < terms.size(); i++) {
            if (i > 0) {
                sql.append(" OR ");
            }
            String like = "like" + i;
            String term = "term" + i;
            sql.append("(p.name ILIKE :").append(like).append(" ESCAPE '\\'")
                    .append(" OR p.name_bn ILIKE :").append(like).append(" ESCAPE '\\'")
                    .append(" OR p.name % :").append(term)
                    .append(" OR p.name_bn % :").append(term)
                    .append(" OR EXISTS (SELECT 1 FROM product_keywords k WHERE k.product_id = p.id AND (")
                    .append("k.keyword ILIKE :").append(like).append(" ESCAPE '\\'")
                    .append(" OR k.keyword % :").append(term).append(")))");
        }
        sql.append(")");
    }

    private void bindTermFilters(Query query, List<String> terms) {
        for (int i = 0; i < terms.size(); i++) {
            String term = terms.get(i);
            query.setParameter("term" + i, term);
            query.setParameter("like" + i, "%" + escapeLike(term) + "%");
        }
    }

    /** Static ORDER BY fragments only — never user input. */
    private String orderBy(ProductSort sort, List<String> terms) {
        if (sort == ProductSort.RELEVANCE && !terms.isEmpty()) {
            return " ORDER BY GREATEST(COALESCE(similarity(p.name, :rankQ), 0), "
                    + "COALESCE(similarity(p.name_bn, :rankQ), 0)) DESC, p.name ASC";
        }
        return switch (sort) {
            case PRICE_ASC -> " ORDER BY COALESCE(p.discount_price, p.base_price) ASC, p.name ASC";
            case PRICE_DESC -> " ORDER BY COALESCE(p.discount_price, p.base_price) DESC, p.name ASC";
            case NEWEST -> " ORDER BY p.created_at DESC, p.name ASC";
            default -> " ORDER BY p.name ASC";
        };
    }

    public static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
