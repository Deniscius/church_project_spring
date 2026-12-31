import React, { useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import MonthNav from '../../../components/ui/MonthNav';
import PageHeader from '../../../components/ui/PageHeader';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PERMISSIONS } from '../../../constants/roles';
import { useLiturgy } from '../../../hooks/queries/useLiturgy';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { addDays } from '../../../utils/celebrationSlots';
import { begun, eventState, KINDS, pointsOf, sortRoles } from '../../../utils/liturgy';
import { isMonth, lastDay } from '../../../utils/months';
import { parishTodayIso } from '../../../utils/parishCalendar';
import PeopleTab from './PeopleTab';
import ServicesTab from './ServicesTab';
import TeamRows from './TeamRows';
import './liturgy.css';

const TABS = [
  { value: 'a-regler', label: 'À régler' },
  { value: 'messes', label: 'Toutes les messes' },
  { value: 'personnes', label: 'Personnes' },
  { value: 'services', label: 'Services' },
];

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
      <MonthNav month={month} onChange={onChange} />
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
            <h2 id={`jour-${iso}`}>{majuscule(formatJour(iso))}</h2>
            <ul className="rows">
              {events.map((event) => {
                const state = eventState(event, data);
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

/** Les points à régler, puis les équipes qui n’attendent plus que la validation, puis les messes passées à noter. */
function ToSettle({ today, data, upcoming }) {
  const past = data.events.filter((event) => event.kind === 'MASS' && begun(event) && event.assignments.length && !event.attendanceAt
    && event.status !== 'CANCELLED' && event.sourceState !== 'REMOVED' && event.startsAt.slice(0, 10) <= today);
  const empty = !data.participants.some((person) => person.active);
  if (empty) {
    return (
      <p role="status">
        Commencez par ajouter les <Link className="linkish" to="/admin/liturgie?vue=personnes">personnes et les groupes</Link> qui servent dans la paroisse. Vous formerez ensuite l’équipe de chaque messe.
      </p>
    );
  }
  return (
    <>
      {upcoming.length ? <TeamRows events={upcoming} data={data} /> : <p role="status">Tout est réglé pour les deux prochaines semaines.</p>}
      {past.length ? (
        <section aria-labelledby="a-noter">
          <h2 id="a-noter">Qui a servi ?</h2>
          <p className="muted">Ces messes ont eu lieu. Notez les absents pour garder un suivi juste.</p>
          <ul className="rows">
            {past.map((event) => (
              <li key={event.id}>
                <Link className="row-link" to={`/admin/liturgie/${event.startsAt.slice(0, 10)}/${event.id}`}>
                  <span><strong>{majuscule(formatJour(event.startsAt))}, {formatHeure(event.startsAt.slice(11, 16))}</strong></span>
                  <Chevron />
                </Link>
              </li>
            ))}
          </ul>
        </section>
      ) : null}
    </>
  );
}

export default function LiturgyPlanningPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const { state: arrival } = useLocation();
  const [params, setParams] = useSearchParams();
  const editable = has(PERMISSIONS.LITURGY_MANAGE);
  const validates = has(PERMISSIONS.LITURGY_VALIDATE);
  const today = parishTodayIso();
  const month = isMonth(params.get('mois')) ? params.get('mois') : today.slice(0, 7);
  const asked = params.get('vue');
  const tab = TABS.some((item) => item.value === asked) ? asked : (params.get('mois') ? 'messes' : 'a-regler');
  // Une semaine en arrière pour les présences, cinq devant pour voir venir une indisponibilité.
  const near = useLiturgy(activeParish?.id, addDays(today, -7), addDays(today, 35));
  const ofMonth = useLiturgy(tab === 'messes' ? activeParish?.id : null, `${month}-01`, lastDay(month));
  const query = tab === 'messes' ? ofMonth : near;
  const upcoming = near.data?.participants.some((person) => person.active) ? near.data.events.filter((event) => !begun(event) && (pointsOf(event, near.data) > 0
    || (validates && event.status === 'DRAFT' && event.sourceState !== 'REMOVED' && event.kind === 'MASS' && event.assignments.length > 0
      && event.startsAt.slice(0, 10) <= addDays(today, 14)))) : [];

  return (
    <div className="stack">
      <PageHeader
        title="Équipes liturgiques"
        subtitle="Qui sert, et qui a confirmé"
        actions={editable && tab === 'messes' ? <Link className="btn btn-primary" to="/admin/liturgie/nouvel-office">Ajouter un office</Link> : null}
      />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      <ViewTabs
        label="Rubrique"
        options={TABS.map((item) => (item.value === 'a-regler' ? { ...item, count: upcoming.length } : item))}
        value={tab}
        onChange={(vue) => setParams(vue === 'a-regler' ? {} : { vue }, { replace: true })}
      />
      {query.error ? <LoadError onRetry={query.refetch}>Impossible d’afficher les équipes.</LoadError> : null}
      {query.isLoading ? <p className="muted">Chargement…</p> : null}
      {query.data && tab === 'a-regler' ? <ToSettle today={today} data={query.data} upcoming={upcoming} /> : null}
      {query.data && tab === 'messes' ? (
        <Month key={month} month={month} today={today} data={query.data} busy={query.isPlaceholderData} onChange={(mois) => setParams({ mois }, { replace: true })} />
      ) : null}
      {query.data && tab === 'personnes' ? <PeopleTab parishId={activeParish.id} data={query.data} editable={editable} canReadChoirs={has(PERMISSIONS.CHOIR_READ)} /> : null}
      {query.data && tab === 'services' ? <ServicesTab parishId={activeParish.id} roles={sortRoles(query.data.roles)} editable={has(PERMISSIONS.SCHEDULE_MANAGE)} /> : null}
    </div>
  );
}
