import React, { useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import PageHeader from '../../../components/ui/PageHeader';
import AppTable from '../../../components/ui/AppTable';
import AppBadge from '../../../components/ui/AppBadge';
import { paymentStatusLabel } from '../../../utils/statusMapper';
import { useTenant } from '../../../hooks/useTenant';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatDateShort } from '../../../utils/formatDate';
import { mapDemandeToPaymentRow } from '../../../utils/apiMappers';
import { useParishDemandesAll, useParishDemandesPage } from '../../../hooks/queries/useParishDemandes';

const columns = [
  { key: 'trackingCode', label: 'Code' },
  { key: 'applicant', label: 'Demandeur' },
  { key: 'type', label: 'Mode' },
  { key: 'amount', label: 'Montant' },
  { key: 'status', label: 'Statut' },
  { key: 'paidAt', label: 'Date' },
];

const STATUS_OPTIONS = [
  { value: '', label: 'Tous' },
  { value: 'NON_PAYE', label: 'Non payés' },
  { value: 'EN_ATTENTE', label: 'En cours' },
  { value: 'PAYE', label: 'Payés' },
  { value: 'ECHOUE', label: 'Échoués' },
];
const PAYMENT_STATUS_FILTERS = new Set(STATUS_OPTIONS.map((option) => option.value).filter(Boolean));

const PAGE_SIZE = 30;

export default function PaymentsPage() {
  const { activeParish } = useTenant();
  const [searchParams, setSearchParams] = useSearchParams();
  const [page, setPage] = useState(0);
  const [modeFilter, setModeFilter] = useState('');
  const [search, setSearch] = useState('');

  const statusParam = searchParams.get('statut') || '';
  const statusFilter = PAYMENT_STATUS_FILTERS.has(statusParam) ? statusParam : '';

  const updateStatusFilter = (value) => {
    const nextParams = new URLSearchParams(searchParams);
    if (value) nextParams.set('statut', value);
    else nextParams.delete('statut');
    setSearchParams(nextParams, { replace: true });
    setPage(0);
  };

  const filtering = Boolean(statusFilter || modeFilter || search.trim());
  const paged = useParishDemandesPage(filtering ? null : activeParish?.id, page, PAGE_SIZE);
  const full = useParishDemandesAll(activeParish?.id, { enabled: filtering });
  const { data, isLoading, error, isFetching } = filtering ? full : paged;

  const pageContent = useMemo(() => {
    const list = Array.isArray(data?.content) ? data.content : (Array.isArray(data) ? data : []);
    return list.map(mapDemandeToPaymentRow);
  }, [data]);

  const totalPages = data?.totalPages ?? (pageContent.length < PAGE_SIZE && page === 0 ? 1 : page + 2);
  const totalElements = data?.totalElements ?? pageContent.length;

  const modeOptions = useMemo(() => {
    const set = new Set();
    pageContent.forEach((row) => {
      const mode = String(row.type || '').trim();
      if (mode && mode !== '—') set.add(mode);
    });
    return [...set].sort((a, b) => a.localeCompare(b, 'fr'));
  }, [pageContent]);

  const rows = useMemo(() => {
    const q = search.trim().toLowerCase();
    return pageContent.filter((row) => {
      if (statusFilter && row.status !== statusFilter) return false;
      if (modeFilter && row.type !== modeFilter) return false;
      if (!q) return true;
      return String(row.trackingCode || '').toLowerCase().includes(q)
        || String(row.applicant || '').toLowerCase().includes(q)
        || String(row.transactionId || '').toLowerCase().includes(q);
    });
  }, [pageContent, statusFilter, modeFilter, search]);

  return (
    <div className="stack">
      <PageHeader
        title="Paiements"
        subtitle="Qui a payé, combien, et ce qu’il reste à encaisser."
      />
      {error ? <p className="text-red-600">{error.message || 'Erreur'}</p> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}

      <div className="filter-chips" role="group" aria-label="Statut de paiement">
        {STATUS_OPTIONS.map((opt) => (
          <button
            key={opt.value || 'ALL'}
            type="button"
            className={`chip${statusFilter === opt.value ? ' is-active' : ''}`}
            aria-pressed={statusFilter === opt.value}
            onClick={() => updateStatusFilter(opt.value)}
          >
            {opt.label}
          </button>
        ))}
      </div>

      <div className="card filters">
        <div className="form-field">
          <label htmlFor="payments-search">Rechercher</label>
          <input
            id="payments-search"
            type="search"
            className="input"
            placeholder="Code, nom ou n° de transaction"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
        <div className="form-field">
          <label htmlFor="payments-mode">Mode de paiement</label>
          <select
            id="payments-mode"
            className="select"
            value={modeFilter}
            onChange={(e) => {
              setModeFilter(e.target.value);
              setPage(0);
            }}
          >
            <option value="">Tous</option>
            {modeOptions.map((mode) => (
              <option key={mode} value={mode}>{mode}</option>
            ))}
          </select>
        </div>
      </div>

      {isLoading ? null : <AppTable
        columns={columns}
        rows={rows}
        ariaLabel="Paiements de la paroisse"
        emptyMessage="Aucun paiement pour ces filtres."
        renderCell={(row, column) => {
          if (column.key === 'trackingCode') {
            return <Link to={`/admin/paiements/${row.id}`}>{row.trackingCode}</Link>;
          }
          if (column.key === 'amount') return formatCurrency(row.amount || 0);
          if (column.key === 'status') return <AppBadge value={row.status} label={paymentStatusLabel(row.status)} />;
          if (column.key === 'paidAt') return formatDateShort(row.paidAt) || '—';
          return row[column.key];
        }}
      />}

      {filtering ? (
        <p className="muted">
          {rows.length} paiement{rows.length > 1 ? 's' : ''}
          {data?.truncated ? ' parmi les 2 000 demandes les plus récentes' : ''}
          {isFetching && !isLoading ? ' · actualisation…' : ''}
        </p>
      ) : (
        <div className="button-row" style={{ justifyContent: 'space-between', alignItems: 'center' }}>
          <p className="muted" style={{ margin: 0 }}>
            Page {page + 1}
            {totalElements != null ? ` · ${totalElements} au total` : ''}
            {isFetching && !isLoading ? ' · actualisation…' : ''}
          </p>
          <div className="button-row">
            <button
              type="button"
              className="btn btn-secondary"
              disabled={page <= 0 || isLoading}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
            >
              Précédent
            </button>
            <button
              type="button"
              className="btn btn-secondary"
              disabled={isLoading || page + 1 >= totalPages || pageContent.length < PAGE_SIZE}
              onClick={() => setPage((p) => p + 1)}
            >
              Suivant
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
