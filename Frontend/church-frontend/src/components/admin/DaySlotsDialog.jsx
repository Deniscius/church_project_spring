import React, { useState } from 'react';
import AppButton from '../ui/AppButton';
import AppDialog from '../ui/AppDialog';
import AppInput from '../ui/AppInput';
import TimePicker from '../ui/TimePicker';
import { formatJour } from '../../utils/formatDate';
import { compareTimeAsc, formatHeure, formatTime } from '../../utils/formatTime';

/** Messes d’une seule date : on en retire, on en ajoute ; la semaine habituelle ne change pas. */
export default function DaySlotsDialog({ date, slots, busy, error, onClose, onSave }) {
  const [draft, setDraft] = useState(() => (slots || []).map((slot) => ({
    horairePublicId: slot.horairePublicId || null,
    heureCelebration: formatTime(slot.heureCelebration) || '',
    libelle: slot.libelle || '',
    natureHonoraire: slot.natureHonoraire || null,
  })));
  const [time, setTime] = useState('');
  const [name, setName] = useState('');
  const [problem, setProblem] = useState('');
  const taken = (value) => draft.some((slot) => slot.heureCelebration === value);

  const add = () => {
    if (!time) { setProblem('Choisissez l’heure de la messe à ajouter.'); return; }
    setDraft((current) => [...current, {
      horairePublicId: null, heureCelebration: time, libelle: name.trim(), natureHonoraire: null,
    }].sort((a, b) => compareTimeAsc(a.heureCelebration, b.heureCelebration)));
    setTime('');
    setName('');
    setProblem('');
  };
  const save = () => {
    // Une heure choisie mais pas ajoutée serait perdue sans que la personne le voie.
    if (time) { setProblem('Touchez « Ajouter cette messe » avant d’enregistrer.'); return; }
    if (!draft.length) { setProblem('Gardez au moins une messe ce jour-là.'); return; }
    onSave(draft.map((slot) => ({ ...slot, libelle: slot.libelle || null })));
  };

  return (
    <AppDialog
      open
      title={`Messes du ${formatJour(date)}`}
      confirmLabel="Enregistrer"
      cancelLabel="Revenir"
      busy={busy}
      size="lg"
      onCancel={onClose}
      onConfirm={save}
    >
      <p>Pour cette date seulement. Les intentions déjà enregistrées gardent leur heure.</p>
      <ul className="day-times">
        {draft.map((slot) => (
          <li key={slot.heureCelebration}>
            <strong>{formatHeure(slot.heureCelebration)}</strong>
            <span>{slot.libelle}</span>
            <button
              type="button"
              className="text-action"
              aria-label={`Retirer la messe de ${formatHeure(slot.heureCelebration)}`}
              onClick={() => setDraft((current) => current.filter((other) => other !== slot))}
            >
              Retirer
            </button>
          </li>
        ))}
      </ul>
      <div className="day-add">
        <h3>Ajouter une messe</h3>
        <TimePicker label="Heure de la messe" value={time} onChange={setTime} isAllowed={(value) => !taken(value)} />
        {time ? (
          <>
            <div className="form-field">
              <label htmlFor="day-slot-name">Nom <span className="optional">(facultatif)</span></label>
              <AppInput id="day-slot-name" maxLength={150} value={name} onChange={(event) => setName(event.target.value)} />
            </div>
            <AppButton variant="secondary" onClick={add}>Ajouter cette messe</AppButton>
          </>
        ) : null}
      </div>
      {problem || error ? <p className="alert-error" role="alert">{problem || error}</p> : null}
    </AppDialog>
  );
}
