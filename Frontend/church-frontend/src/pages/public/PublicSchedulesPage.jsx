import React, { useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import AppButton from '../../components/ui/AppButton';
import AppInput from '../../components/ui/AppInput';
import LoadState from '../../components/public/LoadState';
import { useHorairesPublicActivesQuery } from '../../hooks/queries/usePublicReferentiel';
import { formatHeure, formatTime, getUserTimeZone, PARISH_TIME_ZONE } from '../../utils/formatTime';
import { formatJour } from '../../utils/formatDate';
import { WEEK_DAY_LABELS } from '../../constants/enums';
import { seedDemandeDraftFromSchedule } from '../../utils/demandePrefill';
import { respectsDelay } from '../../utils/celebrationSlots';
import { parishUpcomingWeek } from '../../utils/parishCalendar';
import { parishSlots } from '../../utils/parishSlots';

const PAGE = 12;
const plain = (text) => String(text || '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

export default function PublicSchedulesPage() {
  const navigate = useNavigate();
  const { data, isLoading, isError, refetch } = useHorairesPublicActivesQuery();
  const week = useMemo(() => parishUpcomingWeek(), []);
  const [iso, setIso] = useState(week[0].iso);
  const [query, setQuery] = useState('');
  const [count, setCount] = useState(PAGE);
  const day = week.find((item) => item.iso === iso);

  const parishes = useMemo(() => {
    const words = plain(query).split(/\s+/).filter(Boolean);
    return (Array.isArray(data) ? data : [])
      .filter((parish) => {
        const text = plain(`${parish.paroisseNom} ${parish.doyenneNom || ''}`);
        return words.every((word) => text.includes(word));
      })
      .map((parish) => ({ ...parish, slots: parishSlots(parish, day) }))
      .filter((parish) => parish.slots.length)
      .sort((a, b) => String(a.paroisseNom).localeCompare(String(b.paroisseNom), 'fr'));
  }, [data, query, day]);

  const ask = (parish, slot) => {
    seedDemandeDraftFromSchedule({
      paroissePublicId: parish.paroissePublicId,
      paroisseNom: parish.paroisseNom,
      horairePublicId: slot?.publicId,
      horaireLibelle: slot?.libelle || '',
      heureCelebration: slot ? formatTime(slot.heureCelebration) : '',
      jourSemaine: slot ? slot.jourSemaine || day.day : '',
      dateIso: slot ? iso : '',
      natureHonoraire: slot?.natureHonoraire || '',
    });
    navigate('/demande');
  };

  return (
    <div className="site-width page">
      <h1>Horaires des messes</h1>
      <p className="page-lead">Touchez une heure pour demander cette messe.</p>

      <div className="form-field schedules-search">
        <label htmlFor="horaires-recherche">Paroisse ou quartier</label>
        <AppInput
          id="horaires-recherche"
          type="search"
          autoComplete="off"
          value={query}
          onChange={(event) => { setQuery(event.target.value); setCount(PAGE); }}
        />
      </div>

      <div className="week-picker" role="group" aria-label="Jour">
        {week.map((item, index) => (
          <button
            key={item.iso}
            type="button"
            aria-pressed={item.iso === iso}
            aria-label={formatJour(item.iso)}
            onClick={() => { setIso(item.iso); setCount(PAGE); }}
          >
            <span>{index === 0 ? 'Aujourd’hui' : WEEK_DAY_LABELS[item.day]}</span>
            <strong>{item.dayNum}</strong>
          </button>
        ))}
      </div>

      {isLoading || isError ? (
        <LoadState loading={isLoading} what="les horaires" onRetry={refetch} />
      ) : null}

      {!isLoading && !isError ? (
        <>
          <p className="muted" role="status">
            {parishes.length
              ? `${parishes.length} paroisse${parishes.length > 1 ? 's' : ''}, ${formatJour(iso)}`
              : `Aucune messe annoncée ${formatJour(iso)}${query.trim() ? ` pour « ${query.trim()} »` : ''}.`}
            {getUserTimeZone() !== PARISH_TIME_ZONE ? '. Heures de Lomé.' : ''}
          </p>
          <ul className="parish-list">
            {parishes.slice(0, count).map((parish) => {
              const tooLate = parish.slots.some((slot) => !respectsDelay(iso, slot.heureCelebration, 24));
              return (
                <li key={parish.paroissePublicId}>
                  <div>
                    <h2>{parish.paroisseNom}</h2>
                    {parish.doyenneNom ? <p className="muted">{parish.doyenneNom}</p> : null}
                  </div>
                  <div className="day-slots">
                    {parish.slots.map((slot) => {
                      const label = formatHeure(slot.heureCelebration);
                      return respectsDelay(iso, slot.heureCelebration, 24) ? (
                        <button
                          key={slot.publicId}
                          type="button"
                          className="slot"
                          title={slot.libelle || undefined}
                          aria-label={`Demander la messe de ${label}, ${parish.paroisseNom}`}
                          onClick={() => ask(parish, slot)}
                        >
                          {label}
                        </button>
                      ) : (
                        <span key={slot.publicId} className="slot slot--past" title={slot.libelle || undefined}>{label}</span>
                      );
                    })}
                    {tooLate ? (
                      <button type="button" className="text-button" onClick={() => ask(parish)}>
                        Demander un autre jour
                      </button>
                    ) : null}
                  </div>
                </li>
              );
            })}
          </ul>
          {parishes.length > count ? (
            <AppButton variant="secondary" onClick={() => setCount((n) => n + PAGE)}>
              Voir plus de paroisses
            </AppButton>
          ) : null}
        </>
      ) : null}
    </div>
  );
}
