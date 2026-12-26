package com.bdquickmart.modules.catalog;

import com.bdquickmart.common.exception.BadRequestException;
import com.bdquickmart.modules.catalog.dto.ProductResponse;
import com.bdquickmart.modules.inventory.InventoryEntity;
import com.bdquickmart.modules.inventory.InventoryRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Backend-driven product search, filtering, sorting and suggestions.
 *
 * <p>On PostgreSQL the work is done by {@link ProductSearchRepository} with
 * pg_trgm (GIN trigram indexes, similarity ranking). On other databases (the
 * H2 test profile) the same matching, ranking and sorting rules run in Java so
 * the HTTP contract is identical. User input is always bound as a parameter
 * and the sort key is chosen from the {@link ProductSort} whitelist.
 */
@Service
@Transactional(readOnly = true)
public class ProductSearchService {

    public static final int DEFAULT_PAGE_SIZE = 50;
    public static final int MAX_PAGE_SIZE = 100;
    public static final int MAX_QUERY_LENGTH = 100;
    public static final int MAX_SUGGESTIONS = 8;
    private static final int MAX_TERMS = 12;

    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final ProductKeywordRepository keywordRepository;
    private final SearchSynonymRepository synonymRepository;
    private final ProductSearchRepository searchRepository;
    private final CatalogService catalogService;

    public ProductSearchService(ProductRepository productRepository,
                                InventoryRepository inventoryRepository,
                                ProductKeywordRepository keywordRepository,
                                SearchSynonymRepository synonymRepository,
                                ProductSearchRepository searchRepository,
                                CatalogService catalogService) {
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
        this.keywordRepository = keywordRepository;
        this.synonymRepository = synonymRepository;
        this.searchRepository = searchRepository;
        this.catalogService = catalogService;
    }

    // ------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------

    public List<ProductResponse> search(ProductSearchCriteria raw) {
        ProductSearchCriteria criteria = validate(raw);
        String q = criteria.q();
        ProductSort sort = resolveSort(criteria.sort(), q);
        List<String> terms = expandTerms(q);
        int page = criteria.page() == null ? 0 : criteria.page();
        int size = criteria.size() == null ? DEFAULT_PAGE_SIZE : criteria.size();

        List<ProductEntity> products = searchRepository.isPostgres()
                ? searchRepository.search(criteria, terms, sort, page, size)
                : searchInMemory(criteria, terms, sort, page, size, null);
        return products.stream().map(catalogService::toResponse).toList();
    }

    /** Up to 8 product-name suggestions for the search box. */
    public List<String> suggest(String rawQuery) {
        String q = normaliseQuery(rawQuery);
        if (q == null) {
            return List.of();
        }
        List<String> terms = expandTerms(q);
        if (searchRepository.isPostgres()) {
            return searchRepository.suggest(terms, MAX_SUGGESTIONS);
        }
        List<ProductEntity> products = searchInMemory(
                new ProductSearchCriteria(q, null, null, null, null, true, null, 0,
                        MAX_PAGE_SIZE),
                terms, ProductSort.RELEVANCE, 0, MAX_PAGE_SIZE, MAX_SUGGESTIONS);
        return products.stream().map(ProductEntity::getName).distinct()
                .limit(MAX_SUGGESTIONS).toList();
    }

    /** Synonyms / keyword helpers used by the demo seeder and tests. */
    public List<String> expandTerms(String rawQuery) {
        String q = normaliseQuery(rawQuery);
        if (q == null) {
            return List.of();
        }
        Set<String> tokens = new LinkedHashSet<>();
        tokens.add(q);
        for (String token : q.split("\\s+")) {
            if (token.length() >= 2) {
                tokens.add(token);
            }
        }
        Set<String> expanded = new LinkedHashSet<>(tokens);
        for (SearchSynonymEntity synonym : synonymRepository.findAll()) {
            String term = TrigramSimilarity.normalize(synonym.getTerm());
            String mapped = TrigramSimilarity.normalize(synonym.getMappedTerm());
            for (String token : new ArrayList<>(tokens)) {
                if (token.equals(term)) {
                    expanded.add(mapped);
                }
                if (token.equals(mapped)) {
                    expanded.add(term);
                }
            }
        }
        List<String> result = new ArrayList<>();
        for (String term : expanded) {
            String cleaned = normaliseQuery(term);
            if (cleaned != null && !result.contains(cleaned)) {
                result.add(cleaned);
            }
            if (result.size() >= MAX_TERMS) {
                break;
            }
        }
        return result;
    }

    // ------------------------------------------------------------------
    // Validation / normalisation
    // ------------------------------------------------------------------

    private ProductSearchCriteria validate(ProductSearchCriteria raw) {
        if (raw == null) {
            throw new BadRequestException("Search criteria are required");
        }
        String q = normaliseQuery(raw.q());
        if (raw.minPrice() != null && raw.minPrice().signum() < 0) {
            throw new BadRequestException("minPrice must be >= 0");
        }
        if (raw.maxPrice() != null && raw.maxPrice().signum() < 0) {
            throw new BadRequestException("maxPrice must be >= 0");
        }
        if (raw.minPrice() != null && raw.maxPrice() != null
                && raw.minPrice().compareTo(raw.maxPrice()) > 0) {
            throw new BadRequestException("minPrice must not be greater than maxPrice");
        }
        int page = raw.page() == null ? 0 : raw.page();
        int size = raw.size() == null ? DEFAULT_PAGE_SIZE : raw.size();
        if (page < 0) {
            throw new BadRequestException("page must be >= 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("size must be between 1 and " + MAX_PAGE_SIZE);
        }
        ProductSort.parse(raw.sort()); // validates the whitelist early (400 on unknown)
        return new ProductSearchCriteria(q, raw.categoryId(), raw.minPrice(), raw.maxPrice(),
                raw.inStock(), raw.availableOnly(), raw.sort(), page, size);
    }

    private String normaliseQuery(String value) {
        if (value == null) {
            return null;
        }
        // Strip control characters and collapse whitespace; cap the length.
        String cleaned = value.replaceAll("[\\p{Cntrl}]", " ").trim().replaceAll("\\s+", " ");
        if (cleaned.isEmpty()) {
            return null;
        }
        if (cleaned.length() > MAX_QUERY_LENGTH) {
            cleaned = cleaned.substring(0, MAX_QUERY_LENGTH).trim();
        }
        return cleaned.toLowerCase(Locale.ROOT);
    }

    private ProductSort resolveSort(String rawSort, String q) {
        ProductSort parsed = ProductSort.parse(rawSort);
        if (parsed != null) {
            return parsed;
        }
        return q != null ? ProductSort.RELEVANCE : ProductSort.NAME_ASC;
    }

    // ------------------------------------------------------------------
    // Portable (Java) path — used by H2 tests and any non-PostgreSQL DB
    // ------------------------------------------------------------------

    private List<ProductEntity> searchInMemory(ProductSearchCriteria criteria, List<String> terms,
                                               ProductSort sort, int page, int size,
                                               Integer limitOverride) {
        Map<Long, Integer> stock = new HashMap<>();
        for (InventoryEntity inventory : inventoryRepository.findAll()) {
            stock.put(inventory.getProductId(), inventory.getQuantityOnHand());
        }
        Map<Long, List<String>> keywords = new HashMap<>();
        for (ProductKeywordEntity keyword : keywordRepository.findAll()) {
            keywords.computeIfAbsent(keyword.getProductId(), k -> new ArrayList<>())
                    .add(TrigramSimilarity.normalize(keyword.getKeyword()));
        }

        boolean hasQuery = !terms.isEmpty();
        Map<Long, Double> scores = new HashMap<>();
        List<ProductEntity> matched = new ArrayList<>();
        for (ProductEntity product : productRepository.findAll()) {
            if (product.getDeletedAt() != null) {
                continue;
            }
            if (Boolean.TRUE.equals(criteria.availableOnly()) && !product.isAvailable()) {
                continue;
            }
            if (Boolean.FALSE.equals(criteria.availableOnly()) && product.isAvailable()) {
                continue;
            }
            if (criteria.categoryId() != null
                    && !criteria.categoryId().equals(product.getCategoryId())) {
                continue;
            }
            BigDecimal price = product.effectivePrice();
            if (criteria.minPrice() != null && price.compareTo(criteria.minPrice()) < 0) {
                continue;
            }
            if (criteria.maxPrice() != null && price.compareTo(criteria.maxPrice()) > 0) {
                continue;
            }
            int quantity = stock.getOrDefault(product.getId(), 0);
            if (Boolean.TRUE.equals(criteria.inStock()) && quantity <= 0) {
                continue;
            }
            if (Boolean.FALSE.equals(criteria.inStock()) && quantity > 0) {
                continue;
            }
            if (hasQuery) {
                double score = score(product, keywords.getOrDefault(product.getId(), List.of()),
                        terms);
                if (score < TrigramSimilarity.DEFAULT_THRESHOLD) {
                    continue;
                }
                scores.put(product.getId(), score);
            }
            matched.add(product);
        }

        Comparator<ProductEntity> comparator = comparatorFor(sort, hasQuery, scores);
        matched.sort(comparator);

        int from = Math.min(page * size, matched.size());
        int to = Math.min(from + size, matched.size());
        List<ProductEntity> pageRows = new ArrayList<>(matched.subList(from, to));
        if (limitOverride != null && pageRows.size() > limitOverride) {
            pageRows = new ArrayList<>(pageRows.subList(0, limitOverride));
        }
        return pageRows;
    }

    private double score(ProductEntity product, List<String> keywords, List<String> terms) {
        String name = TrigramSimilarity.normalize(product.getName());
        String nameBn = TrigramSimilarity.normalize(product.getNameBn());
        double best = 0.0;
        for (String term : terms) {
            if (!name.isEmpty() && name.contains(term)) {
                best = Math.max(best, 1.0);
            }
            if (!nameBn.isEmpty() && nameBn.contains(term)) {
                best = Math.max(best, 1.0);
            }
            for (String keyword : keywords) {
                if (keyword.contains(term)) {
                    best = Math.max(best, 0.98);
                }
                best = Math.max(best, TrigramSimilarity.similarity(keyword, term));
            }
            best = Math.max(best, TrigramSimilarity.similarity(name, term));
            best = Math.max(best, TrigramSimilarity.similarity(nameBn, term));
        }
        return best;
    }

    private Comparator<ProductEntity> comparatorFor(ProductSort sort, boolean hasQuery,
                                                    Map<Long, Double> scores) {
        Comparator<ProductEntity> byName = Comparator.comparing(
                p -> p.getName() == null ? "" : p.getName().toLowerCase(Locale.ROOT));
        return switch (sort) {
            case PRICE_ASC -> Comparator.comparing(ProductEntity::effectivePrice).thenComparing(byName);
            case PRICE_DESC -> Comparator.comparing(ProductEntity::effectivePrice)
                    .reversed().thenComparing(byName);
            case NEWEST -> Comparator.comparing(ProductEntity::getCreatedAt,
                    Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(byName);
            case RELEVANCE -> {
                if (!hasQuery) {
                    yield byName;
                }
                yield Comparator.<ProductEntity>comparingDouble(
                                p -> scores.getOrDefault(p.getId(), 0.0))
                        .reversed().thenComparing(byName);
            }
            default -> byName;
        };
    }
}
