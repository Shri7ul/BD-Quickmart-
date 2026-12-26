package com.bdquickmart.modules.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Small, honest synonym table: a Bangla or Banglish grocery term mapped to a
 * common English catalog term (for example chal / চাল -> rice). Search expands
 * a query with matching synonyms in both directions. Seeded by V5.
 */
@Entity
@Table(name = "search_synonyms",
        uniqueConstraints = @UniqueConstraint(name = "uk_search_synonyms_term_mapped",
                columnNames = {"term", "mapped_term"}))
public class SearchSynonymEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 80)
    private String term;

    @Column(name = "mapped_term", nullable = false, length = 120)
    private String mappedTerm;

    @Column(length = 16)
    private String language;

    protected SearchSynonymEntity() {
        // Required by JPA.
    }

    public SearchSynonymEntity(String term, String mappedTerm, String language) {
        this.term = term;
        this.mappedTerm = mappedTerm;
        this.language = language;
    }

    public Long getId() {
        return id;
    }

    public String getTerm() {
        return term;
    }

    public String getMappedTerm() {
        return mappedTerm;
    }

    public String getLanguage() {
        return language;
    }
}
