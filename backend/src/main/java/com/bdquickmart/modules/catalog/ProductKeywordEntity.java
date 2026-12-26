package com.bdquickmart.modules.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Extra searchable keyword attached to a product (for example Banglish
 * "chal" or Bangla "চাল" for a product named "Miniket Rice"). Additive V5
 * table; a product can have many keywords and a keyword can belong to many
 * products.
 */
@Entity
@Table(name = "product_keywords",
        uniqueConstraints = @UniqueConstraint(name = "uk_product_keywords_product_keyword",
                columnNames = {"product_id", "keyword"}))
public class ProductKeywordEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false, length = 120)
    private String keyword;

    protected ProductKeywordEntity() {
        // Required by JPA.
    }

    public ProductKeywordEntity(Long productId, String keyword) {
        this.productId = productId;
        this.keyword = keyword;
    }

    public Long getId() {
        return id;
    }

    public Long getProductId() {
        return productId;
    }

    public String getKeyword() {
        return keyword;
    }
}
