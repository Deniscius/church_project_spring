import React, { useEffect, useMemo, useState } from 'react';
import MonthCalendar from '../../ui/MonthCalendar';
import TimePicker from '../../ui/TimePicker';
import DayRow from './DayRow';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { formatHeure } from '../../../utils/formatTime';
import { formatJour, groupByMonth } from '../../../utils/formatDate';
import {
  listSeriesStarts,
  NO_CELEBRATION,
  respectsDelay,
  scheduleFromSlot,
  seriesSlots,
} from '../../../utils/celebrationSlots';

/** Triduum, neuvaine, trentaine : un premier jour, puis une heure par jour. */
export default function SeriesDays({ formule, horaires }) {
  const { draft, patch } = usePublicDemandeDraft();
  const { forfait, type } = formule;
  const [editing, setEditing] = useState(false);
  const [customDay, setCustomDay] = useState('');
  const starts = useMemo(() => listSeriesStarts({ horaires, forfait, type }), [horaires, forfait, type]);
  const current = starts.find((start) => start.iso === draft.dateDebut);
  const schedules = draft.dateSchedules || {};

  const slotsOf = (iso, first) => seriesSlots(horaires, iso, forfait)
    .filter((slot) => iso !== first || respectsDelay(iso, slot.heureCelebration, type.delaiMinimumHeures));

  const chooseStart = (iso) => {
    const start = starts.find((item) => item.iso === iso);
    if (!start) {
      patch(NO_CELEBRATION);
      return;
    }
    patch({
      ...NO_CELEBRATION,
      dateDebut: iso,
      datesCelebration: start.dates,
      // Première messe de chaque jour ; la personne ajuste ensuite.
      dateSchedules: Object.fromEntries(start.dates.map((date) => [
        date,
        { ...scheduleFromSlot(slotsOf(date, iso)[0], date), ...(schedules[date] || {}) },
      ])),
    });
  };

  // Un premier jour devenu trop proche est retiré.
  useEffect(() => {
    if (draft.dateDebut && !current) patch(NO_CELEBRATION);
  }, [draft.dateDebut, current, patch]);

  const change = (iso, value) => patch({ dateSchedules: { ...schedules, [iso]: value } });

  if (!starts.length) {
    return (
      <p>
        Le programme de cette paroisse n’a pas assez de messes pour cette demande.
        Adressez-vous à son secrétariat.
      </p>
    );
  }

  const dates = current?.dates || [];
  const hours = [...new Set(dates.map((iso) => formatHeure(
    schedules[iso]?.heurePersonnalisee || schedules[iso]?.heureCelebration
  )))];

  return (
    <>
      <MonthCalendar
        value={draft.dateDebut}
        onSelect={chooseStart}
        isAvailable={(iso) => starts.some((start) => start.iso === iso)}
        min={starts[0].iso}
        max={starts.at(-1).iso}
        marked={dates}
      />

      {dates.length ? (
        <section className="times" aria-label="Vos messes">
          <h2>{dates.length} messes, jusqu’au {formatJour(dates.at(-1))}</h2>
          <p className="series-hours">
            <span>{hours.length === 1 ? `Chaque fois à ${hours[0]}` : `À ${hours.join(', ')} selon les jours`}</span>
            <button type="button" className="text-button" aria-expanded={editing} onClick={() => setEditing(!editing)}>
              {editing ? 'Masquer' : 'Changer les heures'}
            </button>
          </p>
          {editing ? groupByMonth(dates.map((iso) => ({ iso }))).map((month) => (
            <section key={month.key} aria-label={month.label}>
              <h3 className="step-subtitle month">{month.label}</h3>
              <ul className="day-list">
                {month.days.map(({ iso }) => (
                  <DayRow key={iso} iso={iso}>
                    {slotsOf(iso, dates[0]).map((slot) => (
                      <button
                        key={slot.publicId}
                        type="button"
                        className="slot"
                        aria-pressed={!schedules[iso]?.heurePersonnalisee && schedules[iso]?.horairePublicId === slot.publicId}
                        onClick={() => { setCustomDay(''); change(iso, scheduleFromSlot(slot, iso)); }}
                      >
                        {formatHeure(slot.heureCelebration)}
                      </button>
                    ))}
                    {forfait.heurePersonnalise ? (
                      <button
                        type="button"
                        className="slot slot--other"
                        aria-pressed={Boolean(schedules[iso]?.heurePersonnalisee)}
                        aria-expanded={customDay === iso}
                        onClick={() => setCustomDay(customDay === iso ? '' : iso)}
                      >
                        {formatHeure(schedules[iso]?.heurePersonnalisee) || 'Autre'}
                      </button>
                    ) : null}
                    {customDay === iso ? (
                      <TimePicker
                        label={`Autre heure, ${formatJour(iso)}`}
                        value={schedules[iso]?.heurePersonnalisee || ''}
                        isAllowed={(time) => respectsDelay(iso, time, type.delaiMinimumHeures)}
                        onChange={(time) => change(iso, { ...scheduleFromSlot(null, iso), heurePersonnalisee: time })}
                      />
                    ) : null}
                  </DayRow>
                ))}
              </ul>
            </section>
          )) : null}
        </section>
      ) : null}
    </>
  );
}
