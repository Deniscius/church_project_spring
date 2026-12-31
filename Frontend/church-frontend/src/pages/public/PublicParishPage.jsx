import React, { useMemo } from 'react';
import { Link, Navigate, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import DaySlots from '../../components/public/DaySlots';
import LoadState from '../../components/public/LoadState';
import BackButton from '../../components/ui/BackButton';
import { useHorairesPublicActivesQuery } from '../../hooks/queries/usePublicReferentiel';
import { clergyService } from '../../services/clergy.service';
import { DUTIES } from '../../utils/clergy';
import { formatJour, majuscule } from '../../utils/formatDate';
import { parishUpcomingWeek } from '../../utils/parishCalendar';
import { parishSlots } from '../../utils/parishSlots';

/** Les messes de la semaine et le clergé d’une paroisse. */
export default function PublicParishPage() {
  const { parishId } = useParams();
  const { data, isLoading, isError, refetch } = useHorairesPublicActivesQuery();
  const parish = (Array.isArray(data) ? data : []).find((item) => item.paroissePublicId === parishId);
  // Facultatif : la paroisse peut masquer cette liste, et la page reste utile sans elle.
  const clergy = useQuery({ queryKey: ['clergy-public', parishId], queryFn: () => clergyService.publicList(parishId), retry: 1, enabled: Boolean(parish?.pageParoisse) });
  const week = useMemo(() => parishUpcomingWeek(), []);
  const days = parish ? week.map((day) => ({ day, slots: parishSlots(parish, day) })).filter((item) => item.slots.length) : [];

  if (parish && !parish.pageParoisse) return <Navigate to="/horaires" replace />;

  return (
    <div className="site-width page page--narrow">
      <BackButton to="/horaires" label="Horaires des messes" />
      <h1>{parish?.paroisseNom || 'Paroisse'}</h1>
      {parish?.doyenneNom ? <p className="page-lead">{parish.doyenneNom}</p> : null}
      {isLoading || isError ? <LoadState loading={isLoading} what="les horaires" onRetry={refetch} /> : null}
      {data && !parish ? (
        <p role="status">Cette paroisse n’est pas sur Missanye pour le moment. <Link className="linkish" to="/horaires">Voir les autres paroisses</Link>.</p>
      ) : null}
      {parish ? (
        <section className="page-part">
          <h2>Messes de la semaine</h2>
          <p className="muted">{days.length ? 'Touchez une heure pour demander cette messe.' : 'Aucune messe annoncée cette semaine.'}</p>
          <ul className="week-masses">
            {days.map(({ day, slots }) => (
              <li key={day.iso}>
                <h3>{majuscule(formatJour(day.iso))}</h3>
                <DaySlots parish={{ ...parish, slots }} day={day} />
              </li>
            ))}
          </ul>
        </section>
      ) : null}
      {parish && clergy.data?.length ? (
        <section className="page-part">
          <h2>Le clergé de la paroisse</h2>
          <dl className="clergy-names">
            {clergy.data.map((member) => <div key={member.name}><dt>{member.name}</dt><dd>{DUTIES[member.duty]}</dd></div>)}
          </dl>
        </section>
      ) : null}
    </div>
  );
}
