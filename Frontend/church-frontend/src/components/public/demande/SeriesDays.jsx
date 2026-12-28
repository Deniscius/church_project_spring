import React, { useEffect, useMemo, useState } from 'react';
import AppInput from '../../ui/AppInput';
import AppSelect from '../../ui/AppSelect';
import DayRow from './DayRow';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { formatHeure } from '../../../utils/formatTime';
import { formatJour, groupByMonth, majuscule } from '../../../utils/formatDate';
import {
  listSeriesStarts,
  NO_CELEBRATION,
  respectsDelay,
  scheduleFromSlot,
  seriesSlots,
} from '../../../utils/celebrationSlots';

const SHORT = 9;

/** Triduum, neuvaine, trentaine : un premier jour, puis une heure par jour. */
export default function SeriesDays({ formule, horaires }) {
  const { draft, patch } = usePublicDemandeDraft();
  const { forfait, type } = formule;
  const [showAll, setShowAll] = useState(false);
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
  const visible = showAll ? dates : dates.slice(0, SHORT);

  return (
    <>
      <div className="form-field">
        <label htmlFor="fd-premier-jour">Premier jour</label>
        <AppSelect
          id="fd-premier-jour"
          required
          placeholder="Choisir le premier jour"
          value={draft.dateDebut}
          options={starts.map(({ iso }) => ({ value: iso, label: majuscule(formatJour(iso)) }))}
          onChange={chooseStart}
        />
      </div>

      {dates.length ? (
        <>
          <p className="muted">
            {dates.length} messes, jusqu’au {formatJour(dates.at(-1))}. Vous pouvez changer l’heure de chaque jour.
          </p>
          {groupByMonth(visible.map((iso) => ({ iso }))).map((month) => (
            <section key={month.key} aria-label={month.label}>
              <h2 className="step-subtitle month">{month.label}</h2>
              <ul className="day-list">
                {month.days.map(({ iso }) => (
                  <DayRow key={iso} iso={iso}>
                    {slotsOf(iso, dates[0]).map((slot) => (
                      <button
                        key={slot.publicId}
                        type="button"
                        className="slot"
                        aria-pressed={!schedules[iso]?.heurePersonnalisee && schedules[iso]?.horairePublicId === slot.publicId}
                        onClick={() => change(iso, scheduleFromSlot(slot, iso))}
                      >
                        {formatHeure(slot.heureCelebration)}
                      </button>
                    ))}
                    {forfait.heurePersonnalise ? (
                      <label className="slot-custom">
                        <span>Autre</span>
                        <AppInput
                          type="time"
                          aria-label={`Autre heure, ${formatJour(iso)}`}
                          value={schedules[iso]?.heurePersonnalisee || ''}
                          onChange={(event) => change(iso, event.target.value
                            ? { ...scheduleFromSlot(null, iso), heurePersonnalisee: event.target.value }
                            : scheduleFromSlot(slotsOf(iso, dates[0])[0], iso))}
                        />
                      </label>
                    ) : null}
                  </DayRow>
                ))}
              </ul>
            </section>
          ))}
          {dates.length > SHORT && !showAll ? (
            <button type="button" className="text-button" onClick={() => setShowAll(true)}>
              Voir les {dates.length} jours
            </button>
          ) : null}
        </>
      ) : null}
    </>
  );
}
