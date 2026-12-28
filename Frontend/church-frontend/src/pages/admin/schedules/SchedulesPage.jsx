import React from 'react';
import { Link, useLocation } from 'react-router-dom';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { WEEK_DAY_LABELS } from '../../../constants/enums';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { useSchedules } from '../../../hooks/queries/useParishSettings';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { WEEK } from '../../../utils/weekDays';
import './schedules.css';

const byHour = (a, b) => String(a.heureCelebration).localeCompare(String(b.heureCelebration));

function Mass({ mass, canEdit }) {
  const content = (
    <>
      {formatHeure(mass.heureCelebration)}
      <small>{mass.libelle || 'Messe'}{mass.isActive === false ? ', masquée' : ''}</small>
    </>
  );
  const className = `mass${mass.isActive === false ? ' mass--off' : ''}`;
  return canEdit
    ? <Link className={className} to={`${ROUTES.SCHEDULES}/${mass.publicId}/modifier`}>{content}</Link>
    : <span className={className}>{content}</span>;
}

function DateRows({ masses, canEdit }) {
  return (
    <ul className="rows">
      {masses.map((mass) => {
        const content = (
          <>
            <span className="row-time">{formatHeure(mass.heureCelebration)}</span>
            <span>
              <strong>{majuscule(formatJour(mass.dateSpecifique))}</strong>
              <small>
                {mass.libelle || 'Messe'}
                {mass.uniqueSurParoisse ? ', seule messe du jour' : ''}
                {mass.isActive === false ? ', masquée' : ''}
              </small>
            </span>
          </>
        );
        return (
          <li key={mass.publicId}>
            {canEdit ? <Link className="row-link" to={`${ROUTES.SCHEDULES}/${mass.publicId}/modifier`}>{content}<Chevron /></Link> : <div className="row-link">{content}</div>}
          </li>
        );
      })}
    </ul>
  );
}

export default function SchedulesPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const { state: arrival } = useLocation();
  const { data, isLoading, error, refetch } = useSchedules(activeParish?.id);
  const canEdit = has(PERMISSIONS.SCHEDULE_MANAGE);
  const today = parishTodayIso();
  const masses = [...(data || [])].sort(byHour);
  const weekly = masses.filter((mass) => !mass.dateSpecifique);
  const dated = masses.filter((mass) => mass.dateSpecifique).sort((a, b) => a.dateSpecifique.localeCompare(b.dateSpecifique) || byHour(a, b));
  const coming = dated.filter((mass) => mass.dateSpecifique >= today);
  const past = dated.filter((mass) => mass.dateSpecifique < today).reverse();

  return (
    <div className="stack">
      <PageHeader title="Horaires des messes" actions={canEdit ? <Link className="btn btn-primary" to={ROUTES.SCHEDULE_CREATE}>Ajouter une messe</Link> : null} />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les horaires.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data ? (
        <>
          <section>
            <h2>Chaque semaine</h2>
            <dl className="week">
              {WEEK.map((day) => {
                const list = weekly.filter((mass) => mass.jourSemaine === day);
                return (
                  <div key={day}>
                    <dt>{WEEK_DAY_LABELS[day]}</dt>
                    <dd>{list.length ? list.map((mass) => <Mass key={mass.publicId} mass={mass} canEdit={canEdit} />) : <span className="muted">Pas de messe</span>}</dd>
                  </div>
                );
              })}
            </dl>
          </section>
          <section>
            <h2>À une date précise</h2>
            {coming.length ? <DateRows masses={coming} canEdit={canEdit} /> : <p className="muted">Aucune fête ni messe spéciale prévue.</p>}
            {past.length ? <details className="more"><summary>Dates passées ({past.length})</summary><DateRows masses={past} canEdit={canEdit} /></details> : null}
          </section>
        </>
      ) : null}
    </div>
  );
}
