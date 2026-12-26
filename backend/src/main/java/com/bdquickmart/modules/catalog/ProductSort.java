package com.bdquickmart.modules.catalog;

import com.bdquickmart.common.exception.BadRequestException;
import java.util.Locale;

/**
 * Whitelisted sort options for product listings. User input is only ever
 * parsed through {@link #parse(String)}; the resulting enum drives a fixed
 * ORDER BY fragment, so no SQL is built from raw user text.
 */
public enum ProductSort {
    RELEVANCE("relevance"),
    PRICE_ASC("price_asc"),
    PRICE_DESC("price_desc"),
    NAME_ASC("name_asc"),
    NEWEST("newest");

    private final String parameter;

    ProductSort(String parameter) {
        this.parameter = parameter;
    }

    public String parameter() {
        return parameter;
    }

    public static ProductSort parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        for (ProductSort sort : values()) {
            if (sort.parameter.equals(value)) {
                return sort;
            }
        }
        throw new BadRequestException(
                "Unsupported sort '" + raw + "' (allowed: relevance, price_asc, price_desc, name_asc, newest)");
    }
}
