-- =====================================================================
-- BD QuickMart — V6: recommendation query indexes (Step 2, additive only)
-- ---------------------------------------------------------------------
-- Applied by Flyway as a SEPARATE step with the DDL migration role.
--
-- Supports the SQL-only recommendation endpoints:
--   * frequently-bought-together (co-occurrence in DELIVERED orders)
--   * buy-again (customer's own DELIVERED items, most frequent first)
--   * popular (last 30 days of DELIVERED orders)
--
-- No data is changed; indexes only. IF NOT EXISTS keeps re-runs safe.
-- =====================================================================

SET search_path = public;

-- Co-occurrence / popularity grouping by product.
CREATE INDEX IF NOT EXISTS idx_order_items_product
    ON order_items (product_id);

-- Buy-again grouping by customer + order status.
CREATE INDEX IF NOT EXISTS idx_orders_customer_status
    ON orders (customer_id, status);

-- Popular products: recent DELIVERED orders only (partial index).
CREATE INDEX IF NOT EXISTS idx_orders_delivered_created
    ON orders (created_at DESC)
    WHERE status = 'DELIVERED';
