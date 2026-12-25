-- =====================================================================
-- BD QuickMart — V4: low-stock alert model
-- ---------------------------------------------------------------------
-- Applied by Flyway as a SEPARATE step with the DDL migration role, exactly
-- like V1/V2/V3. The runtime application never runs migrations.
--
-- The threshold is ALREADY persisted as inventory.reorder_threshold in V2
-- (NOT NULL DEFAULT 5, CHECK >= 0). No new threshold column is needed.
--
-- This migration makes the alert semantics explicit in the database and fast
-- to query:
--   * low stock is a DERIVED STATE (quantity_on_hand <= reorder_threshold),
--     not an appended event. There are no alert rows to duplicate and no
--     repeated alerts; replenishment above the threshold resolves the state
--     automatically.
--   * a partial index serves the low-stock report without scanning healthy
--     inventory rows at scale.
--   * a view is the single SQL definition of the low-stock projection used
--     by reporting tools. It excludes soft-deleted products.
-- =====================================================================

SET search_path = public;

-- Fast lookup of only the inventory rows currently in an alert state.
CREATE INDEX idx_inventory_low_stock_active
    ON inventory (product_id)
    WHERE quantity_on_hand <= reorder_threshold;

-- Canonical low-stock projection. OUT_OF_STOCK is a stricter sub-state of
-- LOW (quantity 0 is always <= a non-negative threshold).
CREATE VIEW low_stock_products AS
SELECT
    p.public_id        AS product_public_id,
    p.name             AS product_name,
    p.sku              AS sku,
    i.quantity_on_hand AS quantity_on_hand,
    i.reorder_threshold AS reorder_threshold,
    CASE WHEN i.quantity_on_hand = 0 THEN 'OUT_OF_STOCK' ELSE 'LOW' END
                       AS alert_status,
    i.updated_at       AS updated_at
FROM inventory i
JOIN products p ON p.id = i.product_id
WHERE p.deleted_at IS NULL
  AND i.quantity_on_hand <= i.reorder_threshold;
