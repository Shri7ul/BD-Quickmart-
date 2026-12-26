package com.bdquickmart.modules.catalog;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Small trigram-similarity helper used only by the portable (non-PostgreSQL)
 * search path and for ranking in Java. Production PostgreSQL uses pg_trgm's
 * {@code similarity()} / {@code %} operator backed by a GIN index instead.
 * The algorithm mirrors pg_trgm's padding idea: two leading and one trailing
 * space, lowercase, split into 3-character grams, Jaccard index.
 */
public final class TrigramSimilarity {

    public static final double DEFAULT_THRESHOLD = 0.30;

    private TrigramSimilarity() {
    }

    public static double similarity(String a, String b) {
        String x = normalize(a);
        String y = normalize(b);
        if (x.isEmpty() || y.isEmpty()) {
            return 0.0;
        }
        if (x.equals(y)) {
            return 1.0;
        }
        Set<String> gx = trigrams(x);
        Set<String> gy = trigrams(y);
        int intersection = 0;
        for (String gram : gx) {
            if (gy.contains(gram)) {
                intersection++;
            }
        }
        int union = gx.size() + gy.size() - intersection;
        return union == 0 ? 0.0 : (double) intersection / union;
    }

    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static Set<String> trigrams(String value) {
        String padded = "  " + value + " ";
        Set<String> grams = new HashSet<>();
        for (int i = 0; i + 3 <= padded.length(); i++) {
            grams.add(padded.substring(i, i + 3));
        }
        return grams;
    }
}
