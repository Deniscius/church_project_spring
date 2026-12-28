import React, { useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PERMISSIONS } from '../../../constants/roles';
import { useLiturgy } from '../../../hooks/queries/useLiturgy';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { addDays } from '../../../utils/celebrationSlots';
import { formatJour, formatPart, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { eventState, KINDS, sortRoles } from '../../../utils/liturgy';
import { parishTodayIso } from '../../../utils/parishCalendar';
import PeopleTab from './PeopleTab';
import ServicesTab from './ServicesTab';
import './liturgy.css';

const TABS = [
  { value: 'messes', label: 'Messes et offices' },
  { value: 'personnes', label: 'Personnes' },
  { value: 'services', label: 'Services' },
];
const MONTH = /^\d{4}-(0[1-9]|1[0-2])$/;
const nextMonth = (month) => addDays(`${month}-28`, 7).slice(0, 7);
const previousMonth = (month) => addDays(`${month}-01`, -1).slice(0, 7);

function teamSummary(event, participants, roles) {
  const names = [];
  for (const role of roles) {
    for (const link of event.assignments.filter((item) => item.roleCode === role.code)) {
      const name = participants.find((person) => person.id === link.participantId)?.name;
      if (name && !names.includes(name)) names.push(name);
    }
  }
  if (names.length <= 2) return names.join(', ');
  return `${names.slice(0, 2).join(', ')} et ${names.length - 2} autre${names.length > 3 ? 's' : ''}`;
}

function Month({ month, today, data, busy, onChange }) {
  const [withPast, setWithPast] = useState(false);
  const roles = sortRoles(data.roles);
  const past = data.events.filter((event) => event.startsAt.slice(0, 10) < today);
  // Le mois en cours s’ouvre sur aujourd’hui ; un mois passé se montre en entier.
  const hidePast = month === today.slice(0, 7) && !withPast;
  const days = new Map();
  for (const event of hidePast ? data.events.filter((item) => !past.includes(item)) : data.events) {
    const iso = event.startsAt.slice(0, 10);
    days.set(iso, [...(days.get(iso) || []), event]);
  }

  return (
    <>
      <nav className="month-nav" aria-label="Changer de mois">
        <button type="button" className="btn btn-secondary" aria-label="Mois précédent" onClick={() => onChange(previousMonth(month))}><Chevron /></button>
        <h2 aria-live="polite">{majuscule(formatPart(`${month}-15`, { month: 'long', year: 'numeric' }))}</h2>
        <button type="button" className="btn btn-secondary" aria-label="Mois suivant" onClick={() => onChange(nextMonth(month))}><Chevron /></button>
      </nav>
      {hidePast && past.length ? (
        <button type="button" className="text-action" onClick={() => setWithPast(true)}>Voir les jours passés</button>
      ) : null}
      {days.size ? null : (
        <p className="muted" role="status">
          Aucune messe {hidePast ? 'd’ici la fin du mois' : 'ce mois-ci'}. Les messes viennent des <Link to="/admin/horaires">horaires de la paroisse</Link>.
        </p>
      )}
      <div className="liturgy-days" aria-busy={busy}>
        {[...days].map(([iso, events]) => (
          <section key={iso} aria-labelledby={`jour-${iso}`}>
            <h3 id={`jour-${iso}`}>{majuscule(formatJour(iso))}</h3>
            <ul className="rows">
              {events.map((event) => {
                const state = eventState(event);
                return (
                  <li key={event.id}>
                    <Link className="row-link" to={`/admin/liturgie/${iso}/${event.id}`}>
                      <span className="row-time">{formatHeure(event.startsAt.slice(11, 16))}</span>
                      <span>
                        <strong>{event.title}</strong>
                        <small>
                          {teamSummary(event, data.participants, roles) || (event.kind === 'MASS' ? '' : KINDS[event.kind])}
                          <span className={state.due ? 'due' : ''}>{state.label}</span>
                        </small>
                      </span>
                      <Chevron />
                    </Link>
                  </li>
                );
              })}
            </ul>
          </section>
        ))}
      </div>
    </>
  );
}

export default function LiturgyPlanningPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const { state: arrival } = useLocation();
  const [params, setParams] = useSearchParams();
  const editable = has(PERMISSIONS.SCHEDULE_MANAGE);
  const today = parishTodayIso();
  const month = MONTH.test(params.get('mois') || '') ? params.get('mois') : today.slice(0, 7);
  const tab = TABS.some((item) => item.value === params.get('vue')) ? params.get('vue') : 'messes';
  const query = useLiturgy(
    activeParish?.id,
    tab === 'messes' ? `${month}-01` : today,
    tab === 'messes' ? addDays(`${nextMonth(month)}-01`, -1) : today,
  );

  return (
    <div className="stack">
      <PageHeader
        title="Équipes liturgiques"
        subtitle="Qui sert à chaque messe"
        actions={editable && tab === 'messes' ? <Link className="btn btn-primary" to="/admin/liturgie/nouvel-office">Ajouter un office</Link> : null}
      />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      <ViewTabs label="Rubrique" options={TABS} value={tab} onChange={(vue) => setParams(vue === 'messes' ? {} : { vue }, { replace: true })} />
      {query.error ? <LoadError onRetry={query.refetch}>Impossible d’afficher les équipes.</LoadError> : null}
      {query.isLoading ? <p className="muted">Chargement…</p> : null}
      {query.data && tab === 'messes' ? (
        <Month key={month} month={month} today={today} data={query.data} busy={query.isPlaceholderData} onChange={(mois) => setParams({ mois }, { replace: true })} />
      ) : null}
      {query.data && tab === 'personnes' ? <PeopleTab parishId={activeParish.id} data={query.data} editable={editable} canReadChoirs={has(PERMISSIONS.CHOIR_READ)} /> : null}
      {query.data && tab === 'services' ? <ServicesTab parishId={activeParish.id} roles={sortRoles(query.data.roles)} editable={editable} /> : null}
    </div>
  );
}
