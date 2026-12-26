package com.bdquickmart;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.FileCopyUtils;

/** Structural checks on the Step 2 recommendation index migration (no database required). */
@DisplayName("V6 recommendation index migration SQL")
class V6RecommendationIndexesSqlTest {

    private String sql() throws IOException {
        ClassPathResource resource =
                new ClassPathResource("db/migration/V6__recommendation_indexes.sql");
        return new String(FileCopyUtils.copyToByteArray(resource.getInputStream()),
                StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("1. Recommendation indexes exist and are created idempotently")
    void hasRecommendationIndexes() throws Exception {
        String sql = sql();
        assertTrue(sql.contains("CREATE INDEX IF NOT EXISTS idx_order_items_product"));
        assertTrue(sql.contains("CREATE INDEX IF NOT EXISTS idx_orders_customer_status"));
        assertTrue(sql.contains("CREATE INDEX IF NOT EXISTS idx_orders_delivered_created"));
        assertTrue(sql.contains("WHERE status = 'DELIVERED'"));
    }

    @Test
    @DisplayName("2. Migration is additive only (no destructive statements)")
    void isAdditiveOnly() throws Exception {
        String lower = sql().toLowerCase();
        assertFalse(lower.contains("drop "));
        assertFalse(lower.contains("truncate"));
        assertFalse(lower.contains("delete from"));
        assertFalse(lower.contains("alter table"));
    }
}
