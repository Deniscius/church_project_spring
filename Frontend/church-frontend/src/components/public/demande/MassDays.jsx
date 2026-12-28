import React, { useMemo, useRef, useState } from 'react';
import MonthCalendar from '../../ui/MonthCalendar';
import TimePicker from '../../ui/TimePicker';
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

/** Une messe : un jour dans le calendrier, puis une heure. Le premier jour possible est déjà ouvert. */
export default function MassDays({ formule, horaires }) {
  const { draft, patch } = usePublicDemandeDraft();
  const { forfaits, type, speciale } = formule;
  const delay = type.delaiMinimumHeures;
  const min = getMinimumCelebrationDateIso(delay);
  const timesRef = useRef(null);

  const rules = useMemo(() => ({ horaires, forfaits, type, speciale }), [horaires, forfaits, type, speciale]);
  const firstDay = useMemo(() => listMassDays({ count: 1, ...rules })[0]?.iso || '', [rules]);
  const [picked, setPicked] = useState('');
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

  return (
    <>
      <MonthCalendar value={day} onSelect={chooseDay} isAvailable={isAvailable} min={min} max={addDays(min, HORIZON)} />

      {day ? (
        <section className="times" ref={timesRef} aria-label={`Heures, ${formatJour(day)}`}>
          <div className="times-head">
            <h2>{majuscule(formatJour(day))}</h2>
            {prices.length === 1 ? <span>{formatCurrency(prices[0])}</span> : null}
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
                {prices.length > 1 ? <small>{formatCurrency(forfait.montantForfait)}</small> : null}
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
