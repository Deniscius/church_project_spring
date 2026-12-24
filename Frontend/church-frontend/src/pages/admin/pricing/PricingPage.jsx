import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import PageHeader from '../../../components/ui/PageHeader';
import AppTable from '../../../components/ui/AppTable';
import AppBadge from '../../../components/ui/AppBadge';
import AppDialog from '../../../components/ui/AppDialog';
import { useTenant } from '../../../hooks/useTenant';
import { pricingService } from '../../../services/pricing.service';
import { requestTypeService } from '../../../services/requestType.service';
import { formatCurrency } from '../../../utils/formatCurrency';
import { mapForfaitToRow } from '../../../utils/apiMappers';
import { usePermissions } from '../../../hooks/usePermissions';
import { PERMISSIONS } from '../../../constants/roles';

const columns = [
  { key: 'label', label: 'Forfait' },
  { key: 'nature', label: 'Nature' },
  { key: 'amount', label: 'Montant' },
  { key: 'celebrations', label: 'Célébrations' },
  { key: 'allowedDays', label: 'Jours autorisés' },
  { key: 'customHour', label: 'Heure au choix' },
  { key: 'active', label: 'État' },
  { key: 'actions', label: 'Actions' },
];

export default function PricingPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const [rows, setRows] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [pendingDelete, setPendingDelete] = useState(null);
  const [deletingId, setDeletingId] = useState(null);
  const canManage = has(PERMISSIONS.PRICING_MANAGE);

  const remove = async () => {
    if (!pendingDelete) return;
    try {
      setDeletingId(pendingDelete.id);
      setError(null);
      await pricingService.remove(pendingDelete.id);
      setRows((current) => current.filter((row) => row.id !== pendingDelete.id));
      setPendingDelete(null);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Suppression impossible');
    } finally {
      setDeletingId(null);
    }
  };

  useEffect(() => {
    if (!activeParish?.id) {
      setRows([]);
      setLoading(false);
      return;
    }
    let cancelled = false;
    (async () => {
      try {
        setLoading(true);
        setError(null);
        const types = await requestTypeService.getByParish(activeParish.id);
        if (cancelled) return;
        const forfaitLists = await Promise.all(
          (types || []).map((type) => pricingService.getByTypeDemande(type.publicId))
        );
        if (cancelled) return;
        const filtered = forfaitLists.flat().filter(Boolean);
        setRows(filtered.map(mapForfaitToRow));
      } catch (e) {
        if (!cancelled) setError(e instanceof Error ? e.message : 'Erreur');
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [activeParish?.id]);

  return (
    <div className="stack">
      <PageHeader title="Forfaits" subtitle="Les montants proposés aux fidèles pour chaque type de demande."
        actions={canManage ? <Link className="btn btn-primary" to="/admin/forfaits/nouveau">Nouveau forfait</Link> : null} />
      {error ? <p className="text-red-600">{error}</p> : null}
      {loading ? <p className="muted">Chargement…</p> : null}
      {loading ? null : <AppTable
        columns={columns}
        rows={rows}
        renderCell={(row, column) => {
          if (column.key === 'amount') return formatCurrency(row.amount);
          if (column.key === 'customHour') return row.customHour ? 'Oui' : 'Non';
          if (column.key === 'active') return <AppBadge value={row.active} />;
          if (column.key === 'actions') return canManage ? (
            <div className="button-row">
              <Link className="btn btn-secondary" to={`/admin/forfaits/${row.id}/modifier`}>Modifier</Link>
              <button
                type="button"
                className="btn btn-danger"
                disabled={deletingId === row.id}
                onClick={() => setPendingDelete(row)}
              >
                {deletingId === row.id ? 'Suppression…' : 'Supprimer'}
              </button>
            </div>
          ) : '—';
          return row[column.key];
        }}
      />}

      <AppDialog
        open={Boolean(pendingDelete)}
        title="Supprimer le forfait"
        confirmLabel="Supprimer"
        cancelLabel="Annuler"
        danger
        busy={Boolean(deletingId)}
        onCancel={() => setPendingDelete(null)}
        onConfirm={remove}
      >
        <p style={{ margin: 0 }}>Supprimer « {pendingDelete?.label} » ({formatCurrency(pendingDelete?.amount || 0)}) ? Les fidèles ne
          pourront plus le choisir.</p>
      </AppDialog>
    </div>
  );
}
