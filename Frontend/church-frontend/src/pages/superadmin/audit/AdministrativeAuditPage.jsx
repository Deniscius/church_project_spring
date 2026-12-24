import React, { useCallback, useEffect, useMemo, useState } from 'react';
import PageHeader from '../../../components/ui/PageHeader';
import { administrativeAuditService } from '../../../services/administrativeAudit.service';

const ACTION_LABELS = {
  PARISH_REGISTRATION_APPROVED: 'Inscription approuvée',
  PARISH_REGISTRATION_REJECTED: 'Inscription rejetée',
  SUBSCRIPTION_MANUALLY_ACTIVATED: 'Abonnement activé',
  SUBSCRIPTION_EXTENDED: 'Abonnement prolongé',
  SUBSCRIPTION_PENDING_CANCELLED: 'Paiement annulé',
  SUBSCRIPTION_TERMINATED: 'Abonnement résilié',
  AUDIT_EXPORTED: 'Journal exporté',
  USER_PROFILE_UPDATED: 'Profil modifié',
  DEMAND_CREATED: 'Demande créée',
  DEMAND_UPDATED: 'Demande modifiée',
  DEMAND_INTENTION_UPDATED: 'Intention modifiée',
  DEMAND_PAYMENT_MODE_CHANGED: 'Mode de paiement modifié',
  DEMAND_VALIDATION_UPDATED: 'Validation de demande modifiée',
  ONLINE_CHECKOUT_CREATED: 'Session de paiement créée',
  ACCESS_DENIED: 'Accès refusé',
  AUTHENTICATION_FAILED: 'Authentification refusée',
  PAYMENT_CREATED: 'Paiement enregistré',
  PAYMENT_UPDATED: 'Paiement modifié',
  PAYMENT_DELETED: 'Paiement supprimé',
  CASH_COLLECTED: 'Encaissement en espèces',
  ONLINE_PAYMENT_CONFIRMED: 'Paiement en ligne confirmé',
  ONLINE_PAYMENT_FAILED: 'Paiement en ligne échoué',
  DEMAND_CANCELLED: 'Demande annulée',
  USER_PASSWORD_CHANGED: 'Mot de passe changé',
  USER_CREATED: 'Utilisateur créé',
  USER_UPDATED: 'Utilisateur modifié',
  USER_DELETED: 'Utilisateur supprimé',
  PARISH_ACCESS_GRANTED: 'Accès paroissial accordé',
  PARISH_ACCESS_UPDATED: 'Accès paroissial modifié',
  PARISH_ACCESS_REVOKED: 'Accès paroissial révoqué',
  PAYOUT_REQUESTED: 'Reversement demandé',
  PAYOUT_PAID: 'Reversement payé',
  PAYOUT_REJECTED: 'Reversement rejeté',
  LITURGY_EVENT_CREATED: 'Office ajouté',
  LITURGY_EVENT_UPDATED: 'Office modifié',
  LITURGY_STATUS_CHANGED: 'Statut d’un office modifié',
  LITURGY_ASSIGNMENTS_CHANGED: 'Équipe liturgique modifiée',
  LITURGY_ROLE_CHANGED: 'Service liturgique modifié',
  LITURGY_PARTICIPANT_CREATED: 'Intervenant ajouté',
  LITURGY_PARTICIPANT_UPDATED: 'Intervenant modifié',
  LITURGY_PARTICIPANT_ACTIVATION: 'Intervenant activé ou désactivé',
  LITURGY_ABSENCE_CREATED: 'Indisponibilité ajoutée',
  LITURGY_ABSENCE_REMOVED: 'Indisponibilité retirée',
  LITURGY_PROGRAMME_SYNC: 'Planning actualisé',
  LITURGY_PROGRAMME_REMOVED: 'Messe retirée du planning',
  COLLECTION_CREATED: 'Comptage créé',
  COLLECTION_UPDATED: 'Comptage modifié',
  COLLECTION_SUBMITTED: 'Comptage envoyé pour validation',
  COLLECTION_VALIDATED: 'Comptage validé',
  COLLECTION_RETURNED: 'Comptage renvoyé en brouillon',
  COLLECTION_CANCELLED: 'Comptage annulé',
  COLLECTION_REVERSED: 'Comptage corrigé par contre-écriture',
  COLLECTION_MONTH_CLOSED: 'Mois de quêtes clôturé',
  COLLECTION_CATEGORY_CHANGED: 'Catégorie de recette modifiée',
};

const TARGET_LABELS = {
  USERS: 'utilisateur',
  USER: 'utilisateur',
  PAROISSE: 'paroisse',
  PAROISSE_ACCESS: 'accès paroissial',
  DEMANDE: 'demande',
  DEMANDE_DATE: 'date de demande',
  FACTURE: 'facture',
  DETAILS_PAIEMENT: 'paiement',
  PAYMENT: 'paiement',
  COMPTE_PAROISSE: 'compte paroissial',
  ECRITURE_COMPTABLE: 'écriture comptable',
  DEMANDE_REVERSEMENT: 'reversement',
  PAROISSE_ABONNEMENT: 'abonnement',
  SUBSCRIPTION: 'abonnement',
  TYPE_DEMANDE: 'type de demande',
  FORFAIT_TARIF: 'forfait',
  HORAIRE: 'horaire',
  CHORALE: 'chorale',
  CHORALE_INVITATION: 'invitation de chorale',
  TYPE_DEMANDE_JOUR_AUTORISE: 'jours autorisés',
  FORFAIT_TARIF_JOUR_AUTORISE: 'jours du forfait',
  COLLECTION: 'quête',
  LITURGY: 'planning liturgique',
  PASTORAL: 'vie pastorale',
  HTTP: 'accès au site',
};

function targetLabel(value) {
  const label = TARGET_LABELS[value] || String(value || '—').replaceAll('_', ' ').toLowerCase();
  return label.charAt(0).toUpperCase() + label.slice(1);
}

function showValue(value) {
  if (value == null || value === '') return 'vide';
  if (value === true) return 'oui';
  if (value === false) return 'non';
  return typeof value === 'object' ? JSON.stringify(value) : String(value);
}

/** Champs réellement modifiés : { before, after } → lignes « champ : avant → après ». */
function changedFields(changes) {
  if (!changes) return [];
  if (!('before' in changes) && !('after' in changes)) {
    return Object.entries(changes).map(([key, value]) => ({ key, after: showValue(value) }));
  }
  const before = changes.before || {};
  const after = changes.after || {};
  return [...new Set([...Object.keys(before), ...Object.keys(after)])]
    .filter((key) => JSON.stringify(before[key] ?? null) !== JSON.stringify(after[key] ?? null))
    .map((key) => ({
      key,
      before: changes.before ? showValue(before[key]) : null,
      after: changes.after ? showValue(after[key]) : 'supprimé',
    }));
}

function EventDetails({ event }) {
  const fields = changedFields(event.changes);
  // « source=DATABASE; operation=… » est une trace interne : visible seulement dans le détail.
  const technical = /^\w+=/.test(event.details || '');
  return (
    <div>
      {technical ? null : event.details}
      <details>
        <summary>Voir le détail</summary>
        <dl className="audit-changes">
          {fields.map(({ key, before, after }) => (
            <div key={key}>
              <dt>{key.replaceAll('_', ' ')}</dt>
              <dd>{before != null ? `${before} → ` : ''}{after}</dd>
            </div>
          ))}
          {technical ? <div><dt>Trace technique</dt><dd>{event.details}</dd></div> : null}
          <div><dt>Référence de l’élément</dt><dd>{event.targetPublicId || '—'}</dd></div>
          <div><dt>Référence de l’opération</dt><dd>{event.requestId || '—'}</dd></div>
        </dl>
      </details>
    </div>
  );
}

function actionLabel(value) {
  if (ACTION_LABELS[value]) return ACTION_LABELS[value];
  const match = /^DB_(INSERT|UPDATE|DELETE)_(.+)$/.exec(value || '');
  if (match) {
    const verbs = { INSERT: 'Création', UPDATE: 'Modification', DELETE: 'Suppression' };
    return `${verbs[match[1]]} : ${TARGET_LABELS[match[2]] || 'paramètre'}`;
  }
  return value;
}

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleString('fr-FR', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export default function AdministrativeAuditPage() {
  const [events, setEvents] = useState([]);
  const [action, setAction] = useState('ALL');
  const [query, setQuery] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  const [page, setPage] = useState(0);
  const [total, setTotal] = useState(0);
  const [last, setLast] = useState(true);
  const [outcome, setOutcome] = useState('');
  const [from, setFrom] = useState('');
  const [until, setUntil] = useState('');
  const [searchQuery, setSearchQuery] = useState('');
  const [exporting, setExporting] = useState(false);

  useEffect(() => {
    const timer = setTimeout(() => { setSearchQuery(query); setPage(0); }, 300);
    return () => clearTimeout(timer);
  }, [query]);

  const filters = useMemo(() => ({
    ...(action === 'ALL' ? {} : { action }),
    ...(outcome ? { outcome } : {}),
    ...(from ? { from } : {}),
    ...(until ? { until } : {}),
    query: searchQuery,
  }), [action, outcome, from, until, searchQuery]);

  const load = useCallback(async (signal) => {
    try {
      setLoading(true);
      setError(null);
      const data = await administrativeAuditService.search({ ...filters, page, size: 25 });
      if (signal?.aborted) return;
      setEvents(data.content || []);
      setTotal(data.totalElements || 0);
      setLast(data.last);
    } catch (e) {
      if (!signal?.aborted) setError(e instanceof Error ? e.message : 'Impossible de charger le journal');
    } finally {
      if (!signal?.aborted) setLoading(false);
    }
  }, [filters, page]);

  useEffect(() => {
    const controller = new AbortController();
    load(controller.signal);
    return () => controller.abort();
  }, [load]);

  async function exportCsv() {
    setExporting(true);
    try {
      const blob = await administrativeAuditService.exportCsv({ ...filters, page: 0 });
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = 'missanye-audit.csv';
      link.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Export indisponible');
    } finally { setExporting(false); }
  }

  const actions = [...new Set([...Object.keys(ACTION_LABELS), ...events.map((e) => e.action)])];
  const visible = events;

  return (
    <div className="stack">
      <PageHeader
        title="Journal administratif"
        subtitle="Qui a fait quoi, et quand. Lecture seule, sans mot de passe ni document d’identité."
        actions={(
          <div className="button-row"><button type="button" className="btn btn-secondary" onClick={() => load()} disabled={loading}>
            {loading ? 'Actualisation…' : 'Actualiser'}
          </button>
          <button type="button" className="btn btn-secondary" onClick={exportCsv} disabled={loading || exporting}>
            {exporting ? 'Export…' : 'Exporter (1 000 lignes max.)'}
          </button></div>
        )}
      />

      {error ? <div className="alert-error" role="alert">{error}</div> : null}

      <div className="card">
        <div className="form-grid">
          <label className="field">
            <span>Type d’action</span>
            <select className="select" value={action} onChange={(e) => { setAction(e.target.value); setPage(0); }}>
              <option value="ALL">Toutes les actions</option>
              {actions.map((value) => (
                <option key={value} value={value}>{actionLabel(value)}</option>
              ))}
            </select>
          </label>
          <label className="field"><span>Résultat</span>
            <select className="select" value={outcome} onChange={(e) => { setOutcome(e.target.value); setPage(0); }}>
              <option value="">Tous</option><option value="SUCCESS">Actions réalisées</option><option value="DENIED">Refus</option>
            </select>
          </label>
          <label className="field"><span>Depuis</span><input className="input" type="datetime-local" value={from} onChange={(e) => { setFrom(e.target.value); setPage(0); }} /></label>
          <label className="field"><span>Jusqu’au</span><input className="input" type="datetime-local" value={until} onChange={(e) => { setUntil(e.target.value); setPage(0); }} /></label>
          <label className="field">
            <span>Rechercher</span>
            <input
              className="input"
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Personne, paroisse ou motif"
            />
          </label>
        </div>
      </div>

      {loading ? <p className="muted">Chargement du journal…</p> : null}

      {!loading && visible.length === 0 ? (
        <div className="empty-state" role="status">
          <h3>Aucun événement</h3>
          <p>Aucune trace ne correspond aux critères actuels.</p>
        </div>
      ) : null}

      {visible.length > 0 ? (
        <div className="card table-card" role="region" aria-label="Journal administratif" tabIndex="0">
          <table className="app-table">
            <thead>
              <tr>
                <th>Date</th>
                <th>Action</th>
                <th>Résultat</th>
                <th>Auteur</th>
                <th>Élément</th>
                <th>Détails</th>
              </tr>
            </thead>
            <tbody>
              {visible.map((event) => (
                <tr key={event.publicId}>
                  <td data-label="Date">{formatDateTime(event.occurredAt)}</td>
                  <td data-label="Action">
                    <strong>{actionLabel(event.action)}</strong>
                  </td>
                  <td data-label="Résultat">{event.outcome === 'DENIED' ? 'Refusé' : 'Réalisé'}</td>
                  <td data-label="Auteur">
                    <div className="cell-stack">
                      <span>{!event.actorName || event.actorName === 'Opération SQL' ? 'Système' : event.actorName}</span>
                      {event.actorUsername && !['SYSTEM', 'ANONYMOUS'].includes(event.actorUsername) ? (
                        <span className="muted">{event.actorUsername}</span>
                      ) : null}
                    </div>
                  </td>
                  <td data-label="Élément">{targetLabel(event.targetType)}</td>
                  <td data-label="Détails"><EventDetails event={event} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : null}
      <nav aria-label="Pages du journal" className="button-row">
        <button className="btn btn-secondary" disabled={loading || page === 0} onClick={() => setPage((p) => p - 1)}>Précédent</button>
        <span>Page {page + 1} · {total} résultat{total > 1 ? 's' : ''}</span>
        <button className="btn btn-secondary" disabled={loading || last} onClick={() => setPage((p) => p + 1)}>Suivant</button>
      </nav>
    </div>
  );
}
