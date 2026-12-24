import React, { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import PageHeader from '../../components/ui/PageHeader';
import AppCard from '../../components/ui/AppCard';
import AppBadge from '../../components/ui/AppBadge';
import { paymentStatusLabel } from '../../utils/statusMapper';
import { useTenant } from '../../hooks/useTenant';
import { formatParishTimeInUserZone } from '../../utils/formatTime';
import { useParishDemandeStats } from '../../hooks/queries/useParishDemandes';
import { useParishProgrammeQuery } from '../../hooks/queries/useParishProgramme';
import {
  useParishPastCelebrations,
  useParishUpcomingCelebrations,
} from '../../hooks/queries/useParishUpcomingCelebrations';
import { WEEK_DAY_LABELS } from '../../constants/enums';
import { isCelebrationSlotAvailable } from '../../utils/schedulingUtils';
import { ROUTES, routePath } from '../../constants/routes';
import { formatFideleName } from '../../utils/personName';
import DashboardUnpaidRequests from '../../components/admin/DashboardUnpaidRequests';
import './DashboardPage.css';

const UPCOMING_DAYS = 14;
const PAST_DAYS = 14;
const ROWS_SHOWN = 8;

function formatProgrammeDate(iso) {
  if (!iso) return '—';
  try {
    return new Date(`${iso}T12:00:00`).toLocaleDateString('fr-FR', {
      weekday: 'short',
      day: '2-digit',
      month: 'short',
    });
  } catch {
    return iso;
  }
}

function dayProgrammeUrl(date) {
  return routePath(ROUTES.DAILY_PROGRAMME, { date });
}

function DashboardKpiCard({ title, value, subtitle, to, action }) {
  return (
    <Link
      className="dashboard-kpi-link"
      to={to}
      aria-label={`${title} — ${action}`}
    >
      <AppCard title={title}>
        <div className="kpi dashboard-kpi">
          <strong>{value}</strong>
          <span className="page-subtitle">{subtitle}</span>
          <span className="dashboard-kpi-action">
            {action}
            <span aria-hidden="true">→</span>
          </span>
        </div>
      </AppCard>
    </Link>
  );
}

function CelebrationStatusStack({ item, includeCelebrated = false }) {
  return (
    <div className="dashboard-upcoming-statuses">
      <AppBadge value={item.statutDemande} />
      <AppBadge value={item.statutPaiement} label={paymentStatusLabel(item.statutPaiement)} />
      {includeCelebrated && item.celebre ? (
        <span className="badge badge-success">Célébrée</span>
      ) : null}
      {item.disponible === false ? (
        <span className="badge badge-danger">
          {item.indisponibiliteMotif || 'Indisponible'}
        </span>
      ) : null}
    </div>
  );
}

/** Les premières célébrations, puis la suite à la demande : le tableau de bord reste court. */
function CelebrationsTable({ items, emptyMessage, history = false }) {
  const [all, setAll] = useState(false);
  const visible = all ? items : items.slice(0, ROWS_SHOWN);
  if (!items.length) return <p className="muted" style={{ margin: 0 }}>{emptyMessage}</p>;
  return (
    <>
      <div className="table-card">
        <table className="app-table">
          <thead>
            <tr>
              <th>Date</th>
              <th>Heure</th>
              <th>Intention</th>
              <th>Demande</th>
              <th>Statuts</th>
            </tr>
          </thead>
          <tbody>
            {visible.map((item) => (
              <tr key={item.demandeDatePublicId || `${item.demandePublicId}-${item.dateCelebration}-${item.heureCelebration}`}>
                <td data-label="Date">
                  <Link
                    className={`dashboard-day-link${history ? ' is-history' : ''}`}
                    to={dayProgrammeUrl(item.dateCelebration)}
                    title="Ouvrir cette journée"
                  >
                    {formatProgrammeDate(item.dateCelebration)}
                    <span aria-hidden="true">→</span>
                  </Link>
                </td>
                <td data-label="Heure">
                  <strong>{item.heureCelebration ? formatParishTimeInUserZone(item.heureCelebration) : '—'}</strong>
                </td>
                <td data-label="Intention" className="dashboard-upcoming-intention">
                  {item.intention || '—'}
                </td>
                <td data-label="Demande">
                  <span>
                    <Link to={`/admin/demandes/${item.demandePublicId}`}>{item.codeSuivie || 'Voir'}</Link>
                    <span className="muted" style={{ display: 'block', fontSize: '0.85rem' }}>
                      {[item.fidele, item.typeDemandeLibelle].filter(Boolean).join(' · ') || '—'}
                    </span>
                  </span>
                </td>
                <td data-label="Statuts">
                  <CelebrationStatusStack item={item} includeCelebrated={history} />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {items.length > ROWS_SHOWN ? (
        <button type="button" className="btn btn-secondary list-more" onClick={() => setAll((v) => !v)}>
          {all ? 'Réduire la liste' : `Voir les ${items.length - ROWS_SHOWN} autres célébrations`}
        </button>
      ) : null}
    </>
  );
}

export default function DashboardPage() {
  const { activeParish } = useTenant();
  const { data, isLoading, error } = useParishDemandeStats(activeParish?.id);
  const {
    data: programme = [],
    isLoading: programmeLoading,
    error: programmeError,
  } = useParishProgrammeQuery(activeParish?.id);
  const {
    data: upcomingCelebrations = [],
    isLoading: upcomingLoading,
    error: upcomingError,
  } = useParishUpcomingCelebrations(activeParish?.id, UPCOMING_DAYS);
  const {
    data: pastCelebrations = [],
    isLoading: pastLoading,
    error: pastError,
  } = useParishPastCelebrations(activeParish?.id, PAST_DAYS);

  const stats = {
    total: data?.total ?? 0,
    pending: data?.enAttente ?? 0,
    validated: data?.validees ?? 0,
    impayeesProches: data?.impayeesProchesCelebration ?? 0,
  };
  const urgentRequestId = data?.impayeesProches?.[0]?.publicId;
  const recent = (data?.recentes || []).map((d) => ({
    id: d.publicId,
    trackingCode: d.codeSuivie,
    applicant: formatFideleName(d.prenomFidele, d.nomFidele),
    requestType: d.typeDemandeLibelle || '—',
    requestStatus: d.statutDemande,
  }));

  const programmeRows = useMemo(
    () => (programme || [])
      .map((day) => ({
        ...day,
        creneaux: Array.isArray(day.creneaux)
          ? day.creneaux.filter((slot) =>
            isCelebrationSlotAvailable(day.date, slot.heureCelebration)
          )
          : [],
      }))
      .filter((day) => day.creneaux.length > 0),
    [programme]
  );

  return (
    <div className="stack">
      <PageHeader
        title="Tableau de bord"
        subtitle="Ce qui demande votre attention et les prochaines célébrations."
      />
      {error ? <p className="text-red-600">{error.message || 'Erreur'}</p> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}

      {stats.impayeesProches > 0 ? (
        <aside className="unpaid-alert" role="alert">
          <div className="unpaid-alert-icon" aria-hidden="true">!</div>
          <div className="unpaid-alert-body">
            <strong>
              {stats.impayeesProches} célébration{stats.impayeesProches > 1 ? 's' : ''} non payée
              {stats.impayeesProches > 1 ? 's' : ''} à venir
            </strong>
            <p>
              La messe a lieu dans moins de 3 jours. Sans paiement, la demande est annulée
              automatiquement 6 h avant.
            </p>
            <div className="unpaid-alert-actions">
              <Link className="btn btn-primary btn-sm" to={`${ROUTES.REQUESTS}?paiement=NON_PAYE`}>
                Traiter les demandes
              </Link>
              {urgentRequestId ? (
                <Link className="btn btn-secondary btn-sm" to={`/admin/demandes/${urgentRequestId}`}>
                  Voir la plus urgente
                </Link>
              ) : null}
            </div>
          </div>
        </aside>
      ) : null}

      <div className="card-grid dashboard-kpi-grid">
        <DashboardKpiCard
          title="Toutes les demandes"
          value={stats.total}
          subtitle="Depuis le début"
          to={ROUTES.REQUESTS}
          action="Voir la liste"
        />
        <DashboardKpiCard
          title="En attente"
          value={stats.pending}
          subtitle="À examiner"
          to={`${ROUTES.REQUESTS}?statut=EN_ATTENTE`}
          action="Examiner"
        />
        <DashboardKpiCard
          title="Validées"
          value={stats.validated}
          subtitle="Acceptées"
          to={`${ROUTES.REQUESTS}?statut=VALIDEE`}
          action="Voir la liste"
        />
        <DashboardKpiCard
          title="Impayées urgentes"
          value={stats.impayeesProches}
          subtitle="Messe sous 3 jours"
          to={`${ROUTES.PAYMENTS}?statut=NON_PAYE`}
          action="Voir les paiements"
        />
      </div>

      <AppCard
        title={`Prochaines célébrations${upcomingCelebrations.length ? ` (${upcomingCelebrations.length})` : ''}`}
        subtitle={`${UPCOMING_DAYS} prochains jours. Choisissez une date pour ouvrir la journée.`}
      >
        {upcomingError ? (
          <p className="text-red-600">{upcomingError.message || 'Erreur de chargement des programmations'}</p>
        ) : null}
        {upcomingLoading ? <p className="muted">Chargement des célébrations à venir…</p> : null}
        {!upcomingLoading && !upcomingError ? (
          <CelebrationsTable
            items={upcomingCelebrations}
            emptyMessage={`Aucune célébration prévue sur les ${UPCOMING_DAYS} prochains jours.`}
          />
        ) : null}
      </AppCard>

      <DashboardUnpaidRequests key={activeParish?.id || 'none'} parishId={activeParish?.id} />

      <AppCard title="Demandes récentes" subtitle="Les 5 derniers dépôts.">
        <div className="table-card">
          <table className="app-table">
            <thead>
              <tr>
                <th>Code</th>
                <th>Demandeur</th>
                <th>Type</th>
                <th>Statut</th>
              </tr>
            </thead>
            <tbody>
              {recent.map((item) => (
                <tr key={item.id}>
                  <td data-label="Code">
                    <Link to={`/admin/demandes/${item.id}`}>{item.trackingCode}</Link>
                  </td>
                  <td data-label="Demandeur">{item.applicant}</td>
                  <td data-label="Type">{item.requestType}</td>
                  <td data-label="Statut"><AppBadge value={item.requestStatus} /></td>
                </tr>
              ))}
              {!recent.length && !isLoading ? (
                <tr>
                  <td colSpan={4} className="muted" data-label="">
                    Aucune demande pour cette paroisse.
                  </td>
                </tr>
              ) : null}
            </tbody>
          </table>
        </div>
      </AppCard>

      <AppCard
        title="Programme des messes"
        subtitle="14 prochains jours. Choisissez une date pour ouvrir la journée."
      >
        {programmeError ? (
          <p className="text-red-600">{programmeError.message || 'Erreur programme'}</p>
        ) : null}
        {programmeLoading ? <p className="muted">Chargement du programme…</p> : null}
        {!programmeLoading && !programmeError ? (
          <div className="table-card">
            <table className="app-table">
              <thead>
                <tr>
                  <th>Date</th>
                  <th>Créneaux</th>
                  <th>Note</th>
                </tr>
              </thead>
              <tbody>
                {programmeRows.map((day) => (
                  <tr key={day.date}>
                    <td data-label="Date">
                      <Link className="dashboard-day-link" to={dayProgrammeUrl(day.date)}>
                        {formatProgrammeDate(day.date)}
                        <span aria-hidden="true">→</span>
                      </Link>
                      <span className="muted" style={{ display: 'block', fontSize: '0.85em' }}>
                        {WEEK_DAY_LABELS[day.jourSemaine] || day.jourLibelle || day.jourSemaine}
                      </span>
                    </td>
                    <td data-label="Créneaux">
                      <ul style={{ margin: 0, paddingLeft: 18, textAlign: 'left' }}>
                        {day.creneaux.map((c) => (
                          <li key={c.horairePublicId || `${day.date}-${c.heureCelebration}`}>
                            {formatParishTimeInUserZone(c.heureCelebration)}
                            {c.libelle ? ` · ${c.libelle}` : ''}
                            {c.dateSpecifique ? ' · ponctuelle' : ''}
                          </li>
                        ))}
                      </ul>
                    </td>
                    <td data-label="Note" className={day.messeUnique ? undefined : 'is-empty'}>
                      {day.messeUnique ? <strong>Seule messe du jour</strong> : '—'}
                    </td>
                  </tr>
                ))}
                {!programmeRows.length ? (
                  <tr>
                    <td colSpan={3} className="muted" data-label="">
                      Aucun créneau sur les 14 prochains jours.{' '}
                      <Link to="/admin/horaires">Configurer les horaires</Link>
                    </td>
                  </tr>
                ) : null}
              </tbody>
            </table>
          </div>
        ) : null}
      </AppCard>

      <AppCard
        title={`Célébrations passées${pastCelebrations.length ? ` (${pastCelebrations.length})` : ''}`}
        subtitle={`${PAST_DAYS} derniers jours.`}
      >
        {pastError ? (
          <p className="text-red-600">{pastError.message || 'Erreur de chargement de l’historique'}</p>
        ) : null}
        {pastLoading ? <p className="muted">Chargement de l’historique…</p> : null}
        {!pastLoading && !pastError ? (
          <CelebrationsTable
            history
            items={pastCelebrations}
            emptyMessage={`Aucune célébration sur les ${PAST_DAYS} derniers jours.`}
          />
        ) : null}
      </AppCard>
    </div>
  );
}
