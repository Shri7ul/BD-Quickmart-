package com.bdquickmart;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.FileCopyUtils;

/** Structural checks on the Phase 2 wishlist migration (no database required). */
@DisplayName("V3 wishlist migration SQL")
class V3WishlistMigrationSqlTest {

    private String sql() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/V3__wishlist_schema.sql");
        return new String(FileCopyUtils.copyToByteArray(resource.getInputStream()), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("1. Wishlist table, unique pair and ownership keys are present")
    void hasWishlistSchema() throws Exception {
        String sql = sql();
        assertTrue(sql.contains("CREATE TABLE wishlists ("));
        assertTrue(sql.contains("uk_wishlists_user_product UNIQUE (user_id, product_id)"));
        assertTrue(sql.contains("CONSTRAINT fk_wishlists_user FOREIGN KEY (user_id)"));
        assertTrue(sql.contains("CONSTRAINT fk_wishlists_product FOREIGN KEY (product_id)"));
        assertTrue(sql.contains("created_at  TIMESTAMPTZ  NOT NULL"));
        assertTrue(sql.contains("CREATE INDEX idx_wishlists_user"));
    }

    @Test
    @DisplayName("2. No unsafe engine or wildcard constructs")
    void hasNoUnsafeConstructs() throws Exception {
        String sql = sql().toLowerCase();
        assertFalse(sql.contains("engine=innodb"));
        assertFalse(sql.contains("on delete set null"));
    }
}
