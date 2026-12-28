import React, { useState } from 'react';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import TimePicker from '../../../components/ui/TimePicker';
import { useLiturgySave } from '../../../hooks/queries/useLiturgy';
import { durationLabel, KINDS, minutesBetween, plusMinutes } from '../../../utils/liturgy';

const DURATIONS = [30, 45, 60, 90, 120, 180, 240, 480, 720, 1440, 2880, 4320];

/** Office hors programme, ou durée et lieu d’une messe du programme. */
export default function EventForm({ event, parishId, confirmLabel, secondary = false, onSaved }) {
  const fromProgramme = Boolean(event.sourceHoraireId);
  const [draft, setDraft] = useState(() => ({
    title: event.title || '',
    kind: event.kind,
    day: event.startsAt?.slice(0, 10) || '',
    time: event.startsAt?.slice(11, 16) || '',
    minutes: event.startsAt ? minutesBetween(event.startsAt, event.endsAt) : 60,
    place: event.place || '',
  }));
  const [problem, setProblem] = useState('');
  const save = useLiturgySave(parishId, { onSuccess: (created, [[, , body]]) => onSaved(body, created?.id) });
  const change = (values) => { setProblem(''); setDraft((current) => ({ ...current, ...values })); };
  const durations = DURATIONS.includes(draft.minutes) ? DURATIONS : [...DURATIONS, draft.minutes].sort((a, b) => a - b);

  const submit = (submitEvent) => {
    submitEvent.preventDefault();
    const missing = [
      [!draft.title.trim(), 'Donnez un nom à cet office.'],
      [!draft.day, 'Choisissez le jour.'],
      [!draft.time, 'Choisissez l’heure.'],
      [!draft.place.trim(), 'Écrivez le lieu.'],
    ].find(([test]) => test);
    setProblem(missing ? missing[1] : '');
    if (missing) return;
    const startsAt = `${draft.day}T${draft.time}`;
    const body = {
      title: draft.title.trim(), kind: draft.kind, startsAt, endsAt: plusMinutes(startsAt, draft.minutes), place: draft.place.trim(), version: event.version ?? 0,
    };
    save.mutate([[event.id ? `/evenements/${event.id}` : '/evenements', event.id ? 'PUT' : 'POST', body]]);
  };

  return (
    <form className="liturgy-form" onSubmit={submit}>
      {fromProgramme ? <p className="muted">Le jour et l’heure de cette messe se changent dans les horaires de la paroisse.</p> : (
        <>
          <div className="view-tabs" role="group" aria-label="Type d’office">
            {Object.entries(KINDS).filter(([kind]) => kind !== 'MASS' || event.kind === 'MASS').map(([kind, label]) => (
              <button key={kind} type="button" aria-pressed={draft.kind === kind} onClick={() => change({ kind })}>{label}</button>
            ))}
          </div>
          <div className="form-field">
            <label htmlFor="event-title">Nom</label>
            <AppInput id="event-title" maxLength={150} value={draft.title} onChange={(inputEvent) => change({ title: inputEvent.target.value })} />
          </div>
          <div className="form-field">
            <label htmlFor="event-day">Jour</label>
            <AppInput id="event-day" type="date" value={draft.day} onChange={(inputEvent) => change({ day: inputEvent.target.value })} />
          </div>
          <div className="form-field">
            <span className="field-label">Heure</span>
            <TimePicker label="Heure" value={draft.time} onChange={(time) => change({ time })} />
          </div>
        </>
      )}
      <div className="field-pair">
        <div className="form-field">
          <label htmlFor="event-duration">Durée</label>
          <select id="event-duration" className="select" value={draft.minutes} onChange={(inputEvent) => change({ minutes: Number(inputEvent.target.value) })}>
            {durations.map((minutes) => <option key={minutes} value={minutes}>{durationLabel(minutes)}</option>)}
          </select>
        </div>
        <div className="form-field">
          <label htmlFor="event-place">Lieu</label>
          <AppInput id="event-place" maxLength={150} value={draft.place} onChange={(inputEvent) => change({ place: inputEvent.target.value })} />
        </div>
      </div>
      {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div><AppButton type="submit" variant={secondary ? 'secondary' : 'primary'} loading={save.isPending}>{confirmLabel}</AppButton></div>
    </form>
  );
}
