import React, { useMemo, useRef, useState } from 'react';
import Chevron from '../../ui/Chevron';
import MonthCalendar from '../../ui/MonthCalendar';
import TimePicker from '../../ui/TimePicker';
import DayRow from './DayRow';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { formatHeure, momentDuJour } from '../../../utils/formatTime';
import {
  addDays,
  celebrationFields,
  customForfait,
  forfaitFields,
  listMassDays,
  NO_CELEBRATION,
  respectsDelay,
  slotsForDate,
} from '../../../utils/celebrationSlots';
import { getMinimumCelebrationDateIso } from '../../../utils/schedulingUtils';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';

const HORIZON = 400;
const isSunday = (iso) => new Date(`${iso}T12:00:00Z`).getUTCDay() === 0;

/** Les trois prochains jours de messe, le prochain dimanche et le jour déjà choisi. */
function nextDays(days, chosen) {
  const sunday = days.find(({ iso }) => isSunday(iso));
  return days.filter((day, index) => index < 3 || day === sunday || day.iso === chosen);
}

/**
 * Une messe : un jour dans le calendrier, puis une heure. Le premier jour possible est déjà ouvert.
 * price : écrit un montant (tarif seul au secrétariat, frais compris en ligne).
 * quick : les prochaines messes se choisissent d’un seul toucher ; « Autre jour » ouvre le calendrier.
 */
export default function MassDays({ formule, horaires, quick = false, price = formatCurrency }) {
  const { draft, patch } = usePublicDemandeDraft();
  const { forfaits, type, speciale } = formule;
  const delay = type.delaiMinimumHeures;
  const min = getMinimumCelebrationDateIso(delay);
  const timesRef = useRef(null);

  const rules = useMemo(() => ({ horaires, forfaits, type, speciale }), [horaires, forfaits, type, speciale]);
  const upcoming = useMemo(() => listMassDays({ count: 10, ...rules }), [rules]);
  const firstDay = upcoming[0]?.iso || '';
  const [picked, setPicked] = useState('');
  const [calendar, setCalendar] = useState(!quick || Boolean(draft.heurePersonnalisee));
  const [customOpen, setCustomOpen] = useState(Boolean(draft.heurePersonnalisee));

  const customOn = (iso) => {
    const forfait = customForfait({ iso, ...rules });
    return forfait && respectsDelay(iso, '21:45', delay) ? forfait : null;
  };
  const isAvailable = (iso) => iso >= min && (slotsForDate({ iso, ...rules }).length > 0 || Boolean(customOn(iso)));

  const day = picked || draft.dateDebut || firstDay;
  const slots = day ? slotsForDate({ iso: day, ...rules }) : [];
  const custom = day ? customOn(day) : null;
  const showPicker = Boolean(custom) && (customOpen || !slots.length);
  const prices = [...new Set([...slots.map(({ forfait }) => forfait.montantForfait), ...(custom && showPicker ? [custom.montantForfait] : [])])];

  const chooseDay = (iso) => {
    setPicked(iso);
    setCustomOpen(false);
    // Un autre jour : l’heure choisie avant ne vaut plus.
    if (iso !== draft.dateDebut) patch({ ...NO_CELEBRATION, ...forfaitFields(null) });
    window.requestAnimationFrame(() => timesRef.current?.scrollIntoView({ block: 'nearest' }));
  };

  if (!day && !custom && !formule.prices.some((forfait) => forfait.heurePersonnalise)) {
    return <p>Aucune messe n’est annoncée pour le moment. Adressez-vous au secrétariat de la paroisse.</p>;
  }

  if (!calendar && upcoming.length) {
    const chosenDay = draft.dateDebut && !upcoming.some(({ iso }) => iso === draft.dateDebut)
      ? [{ iso: draft.dateDebut, slots: slotsForDate({ iso: draft.dateDebut, ...rules }) }].filter((d) => d.slots.length)
      : [];
    const rows = nextDays([...upcoming, ...chosenDay], draft.dateDebut);
    return (
      <>
        <ul className="day-list day-list--prices">
          {rows.map(({ iso, slots: hours }) => {
            const sameDay = new Set(hours.map(({ forfait }) => forfait.montantForfait)).size === 1;
            return (
              <DayRow key={iso} iso={iso} price={sameDay ? price(hours[0].forfait.montantForfait) : ''}>
                {hours.map(({ slot, forfait }) => (
                  <button
                    key={slot.publicId}
                    type="button"
                    className="slot"
                    aria-pressed={draft.dateDebut === iso && draft.horairePublicId === slot.publicId}
                    onClick={() => patch(celebrationFields({ iso, slot, forfait }))}
                  >
                    {formatHeure(slot.heureCelebration)}
                    {slot.dateSpecifique && slot.libelle ? <small>{slot.libelle}</small> : null}
                    {!sameDay ? <small>{price(forfait.montantForfait)}</small> : null}
                  </button>
                ))}
              </DayRow>
            );
          })}
        </ul>
        <button type="button" className="line-link" onClick={() => setCalendar(true)}>
          <span>Autre jour</span>
          <Chevron />
        </button>
      </>
    );
  }

  return (
    <>
      <MonthCalendar value={day} onSelect={chooseDay} isAvailable={isAvailable} min={min} max={addDays(min, HORIZON)} />

      {day ? (
        <section className="times" ref={timesRef} aria-label={`Heures, ${formatJour(day)}`}>
          <div className="times-head">
            <h3>{majuscule(formatJour(day))}</h3>
            {prices.length === 1 ? <span>{price(prices[0])}</span> : null}
          </div>
          <div className="times-list">
            {slots.map(({ slot, forfait }) => (
              <button
                key={slot.publicId}
                type="button"
                className="time"
                aria-pressed={draft.dateDebut === day && draft.horairePublicId === slot.publicId}
                onClick={() => {
                  setCustomOpen(false);
                  patch(celebrationFields({ iso: day, slot, forfait }));
                }}
              >
                <strong>{formatHeure(slot.heureCelebration)}</strong>
                <small>{slot.libelle || momentDuJour(slot.heureCelebration)}</small>
                {prices.length > 1 ? <small>{price(forfait.montantForfait)}</small> : null}
              </button>
            ))}
            {custom && slots.length ? (
              <button type="button" className="time time--other" aria-expanded={showPicker} onClick={() => setCustomOpen(!customOpen)}>
                Autre heure
              </button>
            ) : null}
          </div>
          {showPicker ? (
            <TimePicker
              label={`Proposer une heure, ${formatJour(day)}`}
              value={draft.dateDebut === day ? draft.heurePersonnalisee : ''}
              isAllowed={(time) => respectsDelay(day, time, delay)}
              onChange={(time) => patch({
                ...NO_CELEBRATION,
                ...forfaitFields(custom),
                dateDebut: day,
                heurePersonnalisee: time,
              })}
            />
          ) : null}
        </section>
      ) : null}
    </>
  );
}
