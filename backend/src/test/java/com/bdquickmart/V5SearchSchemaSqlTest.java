package com.bdquickmart;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.FileCopyUtils;

/** Structural checks on the Step 2 search migration (no database required). */
@DisplayName("V5 search schema migration SQL")
class V5SearchSchemaSqlTest {

    private String sql() throws IOException {
        ClassPathResource resource = new ClassPathResource("db/migration/V5__search_schema.sql");
        return new String(FileCopyUtils.copyToByteArray(resource.getInputStream()), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("1. pg_trgm, trigram GIN indexes, name_bn and keyword/synonym tables are present")
    void hasSearchSchema() throws Exception {
        String sql = sql();
        assertTrue(sql.contains("CREATE EXTENSION IF NOT EXISTS pg_trgm"));
        assertTrue(sql.contains("ALTER TABLE products ADD COLUMN IF NOT EXISTS name_bn"));
        assertTrue(sql.contains("USING gin (name gin_trgm_ops)"));
        assertTrue(sql.contains("USING gin (name_bn gin_trgm_ops)"));
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS product_keywords"));
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS search_synonyms"));
        assertTrue(sql.contains("ON CONFLICT (term, mapped_term) DO NOTHING"));
    }

    @Test
    @DisplayName("2. Migration is additive only (no destructive statements)")
    void isAdditiveOnly() throws Exception {
        String lower = sql().toLowerCase();
        assertFalse(lower.contains("drop table"));
        assertFalse(lower.contains("drop column"));
        assertFalse(lower.contains("truncate"));
        assertFalse(lower.contains("delete from"));
        assertTrue(lower.contains("if not exists"));
    }
}
