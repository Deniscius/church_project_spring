import React, { useMemo, useState } from 'react';
import AppButton from '../../ui/AppButton';
import AppInput from '../../ui/AppInput';
import DayRow from './DayRow';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { formatHeure } from '../../../utils/formatTime';
import {
  addDays,
  celebrationFields,
  forfaitForSlot,
  listMassDays,
  NO_CELEBRATION,
  forfaitFields,
  respectsDelay,
} from '../../../utils/celebrationSlots';
import { getMinimumCelebrationDateIso, isMesseUniqueDay } from '../../../utils/schedulingUtils';
import { formatCurrency } from '../../../utils/formatCurrency';
import { groupByMonth } from '../../../utils/formatDate';

const PAGE = 10;

/** Une autre heure que celles du programme, quand la paroisse l’autorise. */
function CustomTime({ formule, horaires, min }) {
  const { draft, patch } = usePublicDemandeDraft();
  const [open, setOpen] = useState(Boolean(draft.heurePersonnalisee));
  const [date, setDate] = useState(draft.heurePersonnalisee ? draft.dateDebut : '');
  const [time, setTime] = useState(draft.heurePersonnalisee || '');
  const [error, setError] = useState('');

  const apply = (nextDate, nextTime) => {
    setDate(nextDate);
    setTime(nextTime);
    setError('');
    if (!nextDate || !nextTime) return;
    const forfait = forfaitForSlot({
      forfaits: formule.forfaits,
      type: formule.type,
      iso: nextDate,
      speciale: formule.speciale,
    });
    let problem = '';
    if (!respectsDelay(nextDate, nextTime, formule.type.delaiMinimumHeures)) {
      problem = `Il faut demander au moins ${formule.type.delaiMinimumHeures ?? 24} heures avant.`;
    } else if (isMesseUniqueDay(horaires, nextDate)) {
      problem = 'Ce jour-là, une seule messe est célébrée : choisissez-la dans la liste.';
    } else if (!forfait?.heurePersonnalise) {
      problem = 'La paroisse n’accepte pas d’autre heure ce jour-là.';
    }
    setError(problem);
    patch(problem
      ? { ...NO_CELEBRATION, ...forfaitFields(null) }
      : { ...NO_CELEBRATION, ...forfaitFields(forfait), dateDebut: nextDate, heurePersonnalisee: nextTime });
  };

  if (!open) {
    return (
      <button type="button" className="text-button" onClick={() => setOpen(true)}>
        Proposer une autre heure
      </button>
    );
  }
  return (
    <fieldset className="custom-time">
      <legend>Proposer une autre heure</legend>
      <div className="form-field">
        <label htmlFor="fd-autre-date">Jour</label>
        <AppInput id="fd-autre-date" type="date" min={min} value={date} onChange={(e) => apply(e.target.value, time)} />
      </div>
      <div className="form-field">
        <label htmlFor="fd-autre-heure">Heure</label>
        <AppInput id="fd-autre-heure" type="time" value={time} onChange={(e) => apply(date, e.target.value)} />
      </div>
      {error ? <p className="field-error" role="alert">{error}</p> : null}
    </fieldset>
  );
}

export default function MassDays({ formule, horaires }) {
  const { draft, patch } = usePublicDemandeDraft();
  const min = getMinimumCelebrationDateIso(formule.type.delaiMinimumHeures);
  const [from, setFrom] = useState(() => (
    draft.dateDebut && draft.dateDebut > addDays(min, 14) ? draft.dateDebut : ''
  ));
  const [count, setCount] = useState(PAGE);

  const days = useMemo(() => listMassDays({
    from,
    count: count + 1,
    horaires,
    forfaits: formule.forfaits,
    type: formule.type,
    speciale: formule.speciale,
  }), [from, count, horaires, formule]);

  const customAllowed = formule.prices.some((forfait) => forfait.heurePersonnalise);
  const usual = formule.prices[0]?.montantForfait;

  return (
    <>
      {groupByMonth(days.slice(0, count)).map((month) => (
        <section key={month.key} aria-label={month.label}>
          <h2 className="step-subtitle month">{month.label}</h2>
          <ul className="day-list">
            {month.days.map(({ iso, slots }) => (
              <DayRow key={iso} iso={iso}>
                {slots.map(({ slot, forfait }) => {
                  const selected = draft.dateDebut === iso && draft.horairePublicId === slot.publicId;
                  const surprising = forfait.natureForfait === 'SPECIALE' && !formule.speciale;
                  return (
                    <button
                      key={slot.publicId}
                      type="button"
                      className="slot"
                      aria-pressed={selected}
                      title={slot.libelle || undefined}
                      onClick={() => patch(celebrationFields({ iso, slot, forfait }))}
                    >
                      {formatHeure(slot.heureCelebration)}
                      {surprising && forfait.montantForfait !== usual ? (
                        <small>{formatCurrency(forfait.montantForfait)}</small>
                      ) : null}
                    </button>
                  );
                })}
              </DayRow>
            ))}
          </ul>
        </section>
      ))}

      {!days.length ? (
        <p>Aucune messe n’est annoncée{from ? ' à partir de cette date' : ' pour le moment'}.</p>
      ) : null}

      <div className="day-more">
        {days.length > count ? (
          <AppButton variant="secondary" onClick={() => setCount((n) => n + PAGE)}>
            Voir plus de jours
          </AppButton>
        ) : null}
        <div className="form-field">
          <label htmlFor="fd-a-partir">Aller à une date</label>
          <AppInput
            id="fd-a-partir"
            type="date"
            min={min}
            value={from}
            onChange={(event) => {
              setFrom(event.target.value);
              setCount(PAGE);
            }}
          />
        </div>
      </div>

      {customAllowed ? <CustomTime formule={formule} horaires={horaires} min={min} /> : null}
    </>
  );
}
