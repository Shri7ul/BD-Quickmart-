import { useState } from 'react';

import { DataTable } from '../components/ui/DataTable';
import { StatCard } from '../components/ui/StatCard';
import { errorMessage, inventoryApi } from '../features/api/commerce';
import { useAsync } from '../hooks/useAsync';
import type { LowStockItem } from '../types';

const STATUS_OPTIONS = [
  { value: 'ALL', label: 'All alerts' },
  { value: 'LOW', label: 'Low stock only' },
  { value: 'OUT_OF_STOCK', label: 'Out of stock only' },
] as const;

/**
 * M2.3: operational low-stock console. Every row is a DERIVED state computed
 * from persisted inventory thresholds — no alert records are created, and
 * replenishment above the threshold resolves the row automatically.
 */
export function LowStockPage() {
  const [draftSearch, setDraftSearch] = useState('');
  const [appliedSearch, setAppliedSearch] = useState('');
  const [status, setStatus] = useState<string>('ALL');
  const [editing, setEditing] = useState<LowStockItem | null>(null);
  const [threshold, setThreshold] = useState(0);
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  const { data, loading, error, reload } = useAsync(
    () => inventoryApi.lowStock({
      search: appliedSearch || undefined,
      status: status === 'ALL' ? undefined : status,
    }),
    [appliedSearch, status],
  );

  function applyFilters() {
    setActionError(null);
    setAppliedSearch(draftSearch.trim());
  }

  function clearFilters() {
    setDraftSearch('');
    setAppliedSearch('');
    setStatus('ALL');
    setActionError(null);
  }

  async function saveThreshold() {
    if (!editing) return;
    setBusy(true);
    setActionError(null);
    try {
      await inventoryApi.setThreshold(editing.productPublicId, threshold);
      setEditing(null);
      await reload();
    } catch (err) {
      setActionError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  const filtered = Boolean(appliedSearch || status !== 'ALL');

  return (
    <section className="page">
      <header className="page__header">
        <div>
          <h1 className="page__title">Low-stock alerts</h1>
          <p className="page__subtitle">
            Products at or below their configured threshold, from live inventory data.
          </p>
        </div>
        <button className="btn btn--ghost" type="button" onClick={reload} disabled={loading}>
          {loading ? 'Refreshing…' : 'Refresh'}
        </button>
      </header>

      <div className="stat-grid">
        <StatCard label="Out of stock" value={data?.outOfStockCount ?? '—'} hint="Zero units on hand" />
        <StatCard label="Low stock" value={data?.lowCount ?? '—'} hint="Above zero, at or below threshold" />
        <StatCard label="Total alerting" value={data?.totalItems ?? '—'} hint="Distinct products" />
      </div>

      <section className="panel">
        <div className="filter-bar">
          <label className="field">
            <span>Search product or SKU</span>
            <input
              value={draftSearch}
              onChange={(event) => setDraftSearch(event.target.value)}
              onKeyDown={(event) => { if (event.key === 'Enter') applyFilters(); }}
              placeholder="e.g. rice or SKU-123"
            />
          </label>
          <label className="field">
            <span>Status</span>
            <select value={status} onChange={(event) => setStatus(event.target.value)}>
              {STATUS_OPTIONS.map((option) => (
                <option key={option.value} value={option.value}>{option.label}</option>
              ))}
            </select>
          </label>
          <div className="form-actions">
            <button className="btn btn--primary" type="button" onClick={applyFilters}>Apply</button>
            <button className="btn btn--ghost" type="button" onClick={clearFilters}>Clear</button>
          </div>
        </div>
      </section>

      {error && (
        <p className="alert alert--error" role="alert">
          {errorMessage(error)}{' '}
          <button className="btn btn--small" type="button" onClick={reload}>Retry</button>
        </p>
      )}
      {actionError && <p className="alert alert--error" role="alert">{actionError}</p>}

      <section className="panel">
        <div className="panel__header">
          <h2 className="panel__title">Alerting products</h2>
          {data && <span className="muted">{data.totalItems} shown</span>}
        </div>
        {loading && <p className="panel__body">Loading…</p>}
        {!loading && data && (
          <DataTable<LowStockItem>
            rows={data.items}
            rowKey={(row) => row.productPublicId}
            emptyMessage={filtered
              ? 'No alerting products match these filters.'
              : 'No products are at or below their threshold.'}
            columns={[
              { key: 'productName', header: 'Product', render: (row) => (
                <div>
                  <strong>{row.productName ?? '—'}</strong>
                  {row.sku && <small className="muted"> · {row.sku}</small>}
                </div>
              ) },
              { key: 'quantityOnHand', header: 'On hand' },
              { key: 'reorderThreshold', header: 'Threshold' },
              { key: 'status', header: 'Status', render: (row) => (
                <span className={row.status === 'OUT_OF_STOCK'
                  ? 'badge badge--danger' : 'badge badge--warning'}>
                  {row.status === 'OUT_OF_STOCK' ? 'OUT OF STOCK' : 'LOW STOCK'}
                </span>
              ) },
              { key: 'available', header: 'Available', render: (row) => (
                <span className={row.available ? 'text-success' : 'muted'}>
                  {row.available ? 'Yes' : 'No'}
                </span>
              ) },
              { key: 'updatedAt', header: 'Updated', render: (row) =>
                new Date(row.updatedAt).toLocaleString() },
              { key: 'actions', header: 'Actions', render: (row) => (
                <button
                  className="btn btn--small"
                  type="button"
                  onClick={() => { setEditing(row); setThreshold(row.reorderThreshold); }}
                >Set threshold</button>
              ) },
            ]}
          />
        )}
      </section>

      {editing && (
        <section className="panel">
          <h2 className="panel__title">Configure threshold · {editing.productName ?? editing.productPublicId}</h2>
          <p className="muted">
            Current stock {editing.quantityOnHand} · status{' '}
            {editing.status === 'OUT_OF_STOCK' ? 'OUT OF STOCK' : 'LOW STOCK'}.
            Raising the threshold above stock keeps the alert active; lowering it below
            stock resolves the alert immediately.
          </p>
          <div className="form-grid">
            <label className="field">
              <span>New reorder threshold (≥ 0)</span>
              <input
                type="number"
                min="0"
                max="100000"
                value={threshold}
                onChange={(event) => setThreshold(Number(event.target.value))}
              />
            </label>
            <div className="form-actions field--wide">
              <button className="btn btn--primary" type="button" onClick={saveThreshold} disabled={busy}>
                {busy ? 'Saving…' : 'Save threshold'}
              </button>
              <button className="btn btn--ghost" type="button" onClick={() => setEditing(null)} disabled={busy}>
                Cancel
              </button>
            </div>
          </div>
        </section>
      )}
    </section>
  );
}
