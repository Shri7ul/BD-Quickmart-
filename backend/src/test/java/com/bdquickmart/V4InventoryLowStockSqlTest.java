package com.bdquickmart;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.FileCopyUtils;

/** Structural checks on the Phase 2 low-stock migration (no database required). */
@DisplayName("V4 inventory low-stock migration SQL")
class V4InventoryLowStockSqlTest {

    private String sql() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/V4__inventory_low_stock.sql");
        return new String(FileCopyUtils.copyToByteArray(resource.getInputStream()), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("1. Partial index and canonical low-stock view are present")
    void hasLowStockModel() throws Exception {
        String sql = sql();
        assertTrue(sql.contains("CREATE INDEX idx_inventory_low_stock_active"));
        assertTrue(sql.contains("WHERE quantity_on_hand <= reorder_threshold"));
        assertTrue(sql.contains("CREATE VIEW low_stock_products AS"));
        assertTrue(sql.contains("CASE WHEN i.quantity_on_hand = 0 THEN 'OUT_OF_STOCK' ELSE 'LOW' END"));
        assertTrue(sql.contains("p.deleted_at IS NULL"));
    }

    @Test
    @DisplayName("2. No new threshold column and no appended alert table")
    void keepsThresholdInV2() throws Exception {
        String sql = sql().toLowerCase();
        assertFalse(sql.contains("alter table inventory"));
        assertFalse(sql.contains("create table")); // derived state: no alert rows to duplicate
        assertTrue(sql.contains("already persisted"));
    }
}
