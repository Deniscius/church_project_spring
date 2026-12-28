import React, { useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import PageHeader from '../../components/ui/PageHeader';
import Chevron from '../../components/ui/Chevron';
import { useAuth } from '../../hooks/useAuth';
import { useTenant } from '../../hooks/useTenant';
import { usePermissions } from '../../hooks/usePermissions';
import { useParishDemandeStats } from '../../hooks/queries/useParishDemandes';
import { useParishProgrammeQuery } from '../../hooks/queries/useParishProgramme';
import { useParishCelebrationsForDay } from '../../hooks/queries/useParishCelebrations';
import { PERMISSIONS } from '../../constants/roles';
import { ROUTES, routePath } from '../../constants/routes';
import { addDays } from '../../utils/celebrationSlots';
import { formatJour, majuscule } from '../../utils/formatDate';
import { parishTodayIso } from '../../utils/parishCalendar';
import { compareTimeAsc, formatHeure, formatTime } from '../../utils/formatTime';
import { formatCurrency } from '../../utils/formatCurrency';
import { formatFideleName } from '../../utils/personName';
import './DashboardPage.css';

function LoadError({ children, onRetry }) {
  return (
    <p className="alert-error" role="alert">
      {children}{' '}
      <button type="button" className="linkish" onClick={onRetry}>Réessayer</button>
    </p>
  );
}

function TodoRow({ to, title, detail }) {
  return (
    <li>
      <Link className="row-link" to={to}>
        <span><strong>{title}</strong><small>{detail}</small></span>
        <Chevron />
      </Link>
    </li>
  );
}

function Todo({ parishId }) {
  const { has } = usePermissions();
  const { data, isLoading, error, refetch } = useParishDemandeStats(parishId);
  const canAnswer = has(PERMISSIONS.DEMAND_VALIDATE);
  const canCollect = has(PERMISSIONS.PAYMENT_MANAGE);

  if (isLoading) return <p className="muted">Chargement…</p>;
  if (error) return <LoadError onRetry={refetch}>Impossible d’afficher ce qui reste à faire.</LoadError>;

  const waiting = data?.enAttente ?? 0;
  // Une messe spéciale se paie après la réponse de la paroisse : elle figure déjà dans la première ligne.
  const unpaid = (data?.impayeesProches || []).filter((item) => item.statutDemande !== 'EN_ATTENTE');
  const more = (data?.impayeesProchesCelebration ?? 0) > (data?.impayeesProches || []).length;
  if (!waiting && !unpaid.length && !more) return <p className="muted">Rien à faire pour le moment.</p>;

  return (
    <ul className="rows">
      {waiting ? (
        <TodoRow
          to={`${ROUTES.REQUESTS}?statut=EN_ATTENTE`}
          title={`${canAnswer ? 'Répondre à ' : ''}${waiting} ${waiting > 1 ? 'messes spéciales' : 'messe spéciale'}${canAnswer ? '' : ` ${waiting > 1 ? 'attendent' : 'attend'} une réponse`}`}
          detail={canAnswer ? 'À accepter ou à refuser' : 'Le curé ou l’administrateur doit accepter ou refuser'}
        />
      ) : null}
      {unpaid.map((item) => (
        <TodoRow
          key={item.publicId}
          to={`${ROUTES.REQUESTS}/${item.publicId}`}
          title={`${canCollect ? 'Encaisser' : 'Pas encore payé :'} ${formatCurrency(item.montant)}`}
          detail={`${formatFideleName(item.prenomFidele, item.nomFidele)}, messe ${formatJour(item.premiereCelebrationAt || item.datesCelebration?.[0])}`}
        />
      ))}
      {more ? (
        <TodoRow to={`${ROUTES.REQUESTS}?paiement=NON_PAYE`} title="Voir toutes les demandes non payées" detail="Les plus proches sont affichées ici" />
      ) : null}
    </ul>
  );
}

/** Les heures du programme du jour, plus celles qui n’y sont pas mais portent une intention. */
function massesOfDay(slots, celebrations) {
  const byTime = new Map();
  const at = (heure, libelle) => {
    const key = formatTime(heure) || '';
    if (!byTime.has(key)) byTime.set(key, { key, heure, libelle: libelle || '', items: [] });
    return byTime.get(key);
  };
  slots.forEach((slot) => at(slot.heureCelebration, slot.libelle));
  celebrations.forEach((item) => at(item.heureCelebration, item.horaireLibelle).items.push(item));
  return [...byTime.values()].sort((a, b) => compareTimeAsc(a.heure, b.heure));
}

function massSummary(items) {
  if (!items.length) return 'Aucune intention';
  const count = `${items.length} intention${items.length > 1 ? 's' : ''}`;
  if (items.every((item) => item.celebre)) return `${count}, messe célébrée`;
  const unpaid = items.filter((item) => item.statutPaiement !== 'PAYE').length;
  if (!unpaid) return count;
  if (items.length === 1) return `${count}, pas encore payée`;
  return `${count}, dont ${unpaid} pas encore payée${unpaid > 1 ? 's' : ''}`;
}

function TodayMasses({ parishId, today }) {
  const programme = useParishProgrammeQuery(parishId, { debut: today, fin: today });
  const celebrations = useParishCelebrationsForDay(parishId, today);
  const masses = useMemo(
    () => massesOfDay(
      (programme.data || []).find((day) => day.date === today)?.creneaux || [],
      celebrations.data || []
    ),
    [programme.data, celebrations.data, today]
  );
  const dayUrl = (date) => routePath(ROUTES.DAILY_PROGRAMME, { date });

  if (programme.isLoading || celebrations.isLoading) return <p className="muted">Chargement…</p>;
  if (programme.error || celebrations.error) {
    return (
      <LoadError onRetry={() => { programme.refetch(); celebrations.refetch(); }}>
        Impossible d’afficher les messes du jour.
      </LoadError>
    );
  }
  return (
    <>
      {masses.length ? (
        <ul className="rows">
          {masses.map((mass) => (
            <li key={mass.key || 'sans-heure'}>
              <Link className="row-link" to={dayUrl(today)}>
                <span className="row-time">{formatHeure(mass.heure) || 'À fixer'}</span>
                <span><strong>{massSummary(mass.items)}</strong>{mass.libelle ? <small>{mass.libelle}</small> : null}</span>
                <Chevron />
              </Link>
            </li>
          ))}
        </ul>
      ) : <p className="muted">Aucune messe aujourd’hui.</p>}
      <p><Link className="text-action" to={dayUrl(addDays(today, 1))}>Voir les messes de demain</Link></p>
    </>
  );
}

export default function DashboardPage() {
  const navigate = useNavigate();
  const { activeParish } = useTenant();
  const { user } = useAuth();
  const { has } = usePermissions();
  const [search, setSearch] = useState('');
  const today = parishTodayIso();
  const canReadRequests = has(PERMISSIONS.DEMAND_READ);

  const find = (event) => {
    event.preventDefault();
    // Le terme peut être un code de suivi : il ne passe jamais dans l’adresse.
    if (search.trim()) navigate(ROUTES.REQUESTS, { state: { search: search.trim() } });
  };

  return (
    <div className="today">
      <PageHeader
        title={majuscule(formatJour(today))}
        actions={(
          <>
            {canReadRequests && !user?.isGlobal ? <Link className="btn btn-secondary" to={ROUTES.CELEBRATION_SHEET}>Imprimer les intentions</Link> : null}
            {has(PERMISSIONS.DEMAND_EDIT) ? <Link className="btn btn-primary" to={ROUTES.REQUEST_CREATE}>Nouvelle demande</Link> : null}
          </>
        )}
      />

      {canReadRequests ? (
        <form className="find" role="search" onSubmit={find}>
          <label htmlFor="today-search">Retrouver une demande</label>
          <div>
            <input id="today-search" type="search" className="input" autoComplete="off" value={search} onChange={(event) => setSearch(event.target.value)} aria-describedby="today-search-hint" />
            <button type="submit" className="btn btn-secondary">Chercher</button>
          </div>
          <small id="today-search-hint">Nom, téléphone ou code de suivi</small>
        </form>
      ) : null}

      <section aria-labelledby="today-todo">
        <h2 id="today-todo">À faire</h2>
        <Todo parishId={activeParish?.id} />
      </section>

      <section aria-labelledby="today-masses">
        <h2 id="today-masses">Messes du jour</h2>
        <TodayMasses parishId={activeParish?.id} today={today} />
      </section>
    </div>
  );
}
