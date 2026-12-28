import React, { useEffect, useMemo, useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import PageHeader from '../../../components/ui/PageHeader';
import AppTable from '../../../components/ui/AppTable';
import AppBadge from '../../../components/ui/AppBadge';
import { paymentStatusLabel } from '../../../utils/statusMapper';
import AppDialog from '../../../components/ui/AppDialog';
import { useTenant } from '../../../hooks/useTenant';
import { requestService } from '../../../services/request.service';
import { formatDateShort } from '../../../utils/formatDate';
import { mapDemandeToRequestRow } from '../../../utils/apiMappers';
import { usePermissions } from '../../../hooks/usePermissions';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { useParishRevision } from '../../../hooks/useParishRevision';
import {
  useInvalidateParishDemandes,
  useParishDemandesAll,
  useParishDemandesPage,
} from '../../../hooks/queries/useParishDemandes';

const PAGE_SIZE = 20;
const REQUEST_STATUS_FILTERS = new Set(['EN_ATTENTE', 'VALIDEE', 'REJETEE', 'ANNULEE']);
const PAYMENT_STATUS_FILTERS = new Set(['NON_PAYE', 'PAYE', 'ECHOUE']);

const columns = [
  { key: 'trackingCode', label: 'Code' },
  { key: 'applicant', label: 'Demandeur' },
  { key: 'requestType', label: 'Type' },
  { key: 'celebrationDates', label: 'Célébration' },
  { key: 'requestStatus', label: 'Demande' },
  { key: 'paymentStatus', label: 'Paiement' },
  { key: 'createdAt', label: 'Déposée le' },
  { key: 'actions', label: 'Actions' },
];

/** « 25/12/2026 » ou « 25/12/2026 + 8 autres » : une trentaine ne remplit plus la ligne. */
function celebrationSummary(row) {
  const dates = row._raw?.datesCelebration || [];
  if (!dates.length) return '—';
  const others = dates.length - 1;
  return `${formatDateShort(dates[0])}${others ? ` + ${others} autre${others > 1 ? 's' : ''}` : ''}`;
}

function normalizeSearchText(value) {
  return String(value ?? '').trim().toLocaleLowerCase('fr');
}

function digitsOnly(value) {
  return String(value ?? '').replace(/\D/g, '');
}

export default function RequestsPage() {
  const revision = useParishRevision();
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const [searchParams, setSearchParams] = useSearchParams();
  const canAudit = has(PERMISSIONS.DEMAND_AUDIT);
  const canDelete = has(PERMISSIONS.DEMAND_DELETE);

  const [page, setPage] = useState(0);
  // Terme saisi sur l’accueil : transmis hors de l’adresse, car ce peut être un code de suivi.
  const initialSearch = useLocation().state?.search || '';
  const [search, setSearch] = useState(initialSearch);
  const [debouncedSearch, setDebouncedSearch] = useState(initialSearch);
  const [listScope, setListScope] = useState(canAudit ? 'ALL' : 'ACTIVE');
  const [deletedRows, setDeletedRows] = useState([]);
  const [deletedLoading, setDeletedLoading] = useState(false);
  const [deletedError, setDeletedError] = useState(null);
  const [pendingDelete, setPendingDelete] = useState(null);
  const [deleting, setDeleting] = useState(false);
  const invalidate = useInvalidateParishDemandes();

  const statusParam = searchParams.get('statut') || '';
  const paymentParam = searchParams.get('paiement') || '';
  const statusFilter = REQUEST_STATUS_FILTERS.has(statusParam) ? statusParam : '';
  const paymentFilter = PAYMENT_STATUS_FILTERS.has(paymentParam) ? paymentParam : '';

  const updateFilterParam = (key, value) => {
    const nextParams = new URLSearchParams(searchParams);
    if (value) nextParams.set(key, value);
    else nextParams.delete(key);
    setSearchParams(nextParams, { replace: true });
    setPage(0);
  };

  const includeDeleted = canAudit && listScope === 'ALL';
  const showDeletedOnly = canAudit && listScope === 'DELETED';

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedSearch(search.trim());
    }, 300);
    return () => window.clearTimeout(timer);
  }, [search]);

  const filtering = Boolean(statusFilter || paymentFilter);
  const paged = useParishDemandesPage(
    showDeletedOnly || filtering ? null : activeParish?.id,
    page,
    PAGE_SIZE,
    includeDeleted,
    debouncedSearch
  );
  const full = useParishDemandesAll(activeParish?.id, {
    enabled: filtering && !showDeletedOnly,
    includeDeleted,
    search: debouncedSearch,
  });
  const { data, isLoading, error, isFetching } = filtering ? full : paged;

  useEffect(() => {
    if (!showDeletedOnly || !activeParish?.id) {
      setDeletedRows([]);
      return undefined;
    }
    let cancelled = false;
    (async () => {
      try {
        setDeletedLoading(true);
        setDeletedError(null);
        const raw = await requestService.getDeletedByParish(activeParish.id);
        if (!cancelled) {
          setDeletedRows((raw || []).map((d) => ({
            ...mapDemandeToRequestRow(d),
            statusDel: true,
          })));
        }
      } catch (e) {
        if (!cancelled) setDeletedError(e instanceof Error ? e.message : 'Erreur');
      } finally {
        if (!cancelled) setDeletedLoading(false);
      }
    })();
    return () => { cancelled = true; };
  }, [showDeletedOnly, activeParish?.id, revision]);

  const rows = useMemo(
    () => (data?.content || []).map(mapDemandeToRequestRow),
    [data]
  );

  const filteredRows = useMemo(() => {
    const source = showDeletedOnly ? deletedRows : rows;
    const term = normalizeSearchText(search);
    const phoneTerm = digitsOnly(search);

    return source.filter((row) => {
      const rawPhone = row._raw?.telFidele || '';
      const matchesPhone = Boolean(term) && (
        normalizeSearchText(rawPhone).includes(term)
        || (phoneTerm.length >= 4 && digitsOnly(rawPhone).includes(phoneTerm))
      );
      const matchesSearch = !term
        || normalizeSearchText(row.trackingCode).includes(term)
        || normalizeSearchText(row.applicant).includes(term)
        || matchesPhone;
      if (showDeletedOnly) return matchesSearch;
      return matchesSearch
        && (!statusFilter || row.requestStatus === statusFilter)
        && (!paymentFilter || row.paymentStatus === paymentFilter);
    });
  }, [rows, deletedRows, showDeletedOnly, search, statusFilter, paymentFilter]);

  const confirmRemove = async () => {
    if (!canDelete || !pendingDelete) return;
    try {
      setDeleting(true);
      await requestService.remove(pendingDelete.id);
      setPendingDelete(null);
      invalidate(activeParish?.id);
      if (showDeletedOnly) {
        setDeletedRows((current) => current.filter((r) => r.id !== pendingDelete.id));
      }
    } finally {
      setDeleting(false);
    }
  };

  const totalPages = data?.totalPages ?? 0;
  const totalElements = showDeletedOnly || filtering ? filteredRows.length : (data?.totalElements ?? 0);

  return (
    <div className="stack">
      <PageHeader
        title="Demandes"
        subtitle={
          canAudit
            ? 'Demandes en cours et archivées de la paroisse.'
            : 'Retrouvez une demande par son code, le nom ou le téléphone.'
        }
        actions={has(PERMISSIONS.DEMAND_EDIT) ? (
          <Link className="btn btn-primary" to={ROUTES.REQUEST_CREATE}>Nouvelle demande</Link>
        ) : null}
      />
      {error || deletedError ? (
        <p className="text-red-600">
          {(error && (error.message || String(error))) || deletedError}
        </p>
      ) : null}
      {(isLoading && !showDeletedOnly) || (deletedLoading && showDeletedOnly) ? (
        <p className="muted">Chargement…</p>
      ) : null}
      <div className="card filters">
        <div className="form-field filters-search">
          <label htmlFor="requests-search">Rechercher</label>
          <input
            id="requests-search"
            type="search"
            className="input"
            placeholder="Code, nom ou téléphone"
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setPage(0);
            }}
          />
        </div>
        {!showDeletedOnly ? (
          <>
            <div className="form-field">
              <label htmlFor="requests-status">Statut de la demande</label>
              <select
                id="requests-status"
                className="select"
                value={statusFilter}
                onChange={(e) => updateFilterParam('statut', e.target.value)}
              >
                <option value="">Tous</option>
                <option value="EN_ATTENTE">En attente</option>
                <option value="VALIDEE">Validée</option>
                <option value="REJETEE">Rejetée</option>
                <option value="ANNULEE">Annulée</option>
              </select>
            </div>
            <div className="form-field">
              <label htmlFor="requests-payment">Paiement</label>
              <select
                id="requests-payment"
                className="select"
                value={paymentFilter}
                onChange={(e) => updateFilterParam('paiement', e.target.value)}
              >
                <option value="">Tous</option>
                <option value="NON_PAYE">Non payée</option>
                <option value="PAYE">Payée</option>
                <option value="ECHOUE">Échouée</option>
              </select>
            </div>
          </>
        ) : null}
        {canAudit ? (
          <div className="form-field">
            <label htmlFor="requests-scope">Afficher</label>
            <select
              id="requests-scope"
              className="select"
              value={listScope}
              onChange={(e) => {
                setListScope(e.target.value);
                setPage(0);
              }}
            >
              <option value="ALL">En cours et archivées</option>
              <option value="ACTIVE">En cours</option>
              <option value="DELETED">Archivées</option>
            </select>
          </div>
        ) : null}
      </div>
      {(showDeletedOnly ? deletedLoading : isLoading) ? null : <AppTable
        columns={columns}
        rows={filteredRows}
        ariaLabel="Demandes de la paroisse"
        emptyMessage="Aucune demande ne correspond. Élargissez la recherche ou les filtres."
        renderCell={(row, column) => {
          if (column.key === 'trackingCode') {
            return (
              <Link to={`/admin/demandes/${row.id}`}>{row.trackingCode}</Link>
            );
          }
          if (column.key === 'paymentStatus') {
            return <AppBadge value={row.paymentStatus} label={paymentStatusLabel(row.paymentStatus)} />;
          }
          if (column.key === 'requestStatus') {
            if (!row.statusDel) return <AppBadge value={row.requestStatus} />;
            return (
              <span>
                <AppBadge value="SUPPRIMEE" />
                {row.deletedAt ? (
                  <small className="muted" style={{ display: 'block' }}>
                    {formatDateShort(row.deletedAt)}{row.deletedByNom ? ` par ${row.deletedByNom}` : ''}
                  </small>
                ) : null}
              </span>
            );
          }
          if (column.key === 'createdAt') return formatDateShort(row.createdAt) || '—';
          if (column.key === 'celebrationDates') return celebrationSummary(row);
          if (column.key === 'actions') {
            return (
              <div className="button-row">
                <Link className="btn btn-secondary" to={`/admin/demandes/${row.id}`}>Voir</Link>
                {!row.statusDel && canDelete ? (
                  <button type="button" className="btn btn-danger" onClick={() => setPendingDelete(row)}>
                    Archiver
                  </button>
                ) : null}
              </div>
            );
          }
          return row[column.key];
        }}
      />}
      {full.data?.truncated && filtering ? (
        <p className="muted" role="status">
          Les 2 000 demandes les plus récentes sont prises en compte. Recherchez un nom ou un code pour aller plus loin.
        </p>
      ) : null}
      {!showDeletedOnly && !filtering ? (
        <div className="button-row" style={{ justifyContent: 'space-between', alignItems: 'center' }}>
          <p className="muted" style={{ margin: 0 }}>
            {totalElements} demande{totalElements > 1 ? 's' : ''}
            {includeDeleted ? ', archives comprises' : ''}
            {isFetching && !isLoading ? ' · actualisation…' : ''}
          </p>
          <div className="button-row">
            <button
              type="button"
              className="btn btn-secondary"
              disabled={page <= 0}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
            >
              Précédent
            </button>
            <span className="muted">
              Page {totalPages === 0 ? 0 : page + 1} / {totalPages}
            </span>
            <button
              type="button"
              className="btn btn-secondary"
              disabled={page >= totalPages - 1 || totalPages === 0}
              onClick={() => setPage((p) => p + 1)}
            >
              Suivant
            </button>
          </div>
        </div>
      ) : (
        <p className="muted">
          {totalElements} demande{totalElements > 1 ? 's' : ''}
          {showDeletedOnly ? ` archivée${totalElements > 1 ? 's' : ''}` : ''}
          {isFetching && !isLoading ? ' · actualisation…' : ''}
        </p>
      )}

      <AppDialog
        open={Boolean(pendingDelete) && canDelete}
        title="Archiver la demande"
        confirmLabel="Archiver"
        cancelLabel="Annuler"
        danger
        busy={deleting}
        onCancel={() => setPendingDelete(null)}
        onConfirm={confirmRemove}
      >
        {pendingDelete ? (
          <p style={{ margin: 0 }}>
            Archiver la demande « {pendingDelete.trackingCode} » de {pendingDelete.applicant} ? Elle disparaît
            des listes courantes. Une trace reste consultable, avec votre nom et l’heure.
          </p>
        ) : null}
      </AppDialog>
    </div>
  );
}
