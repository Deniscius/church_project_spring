import React, { useState } from 'react';
import { DAYS, weekdayOf } from '../../utils/pastoral';
import { formatDate } from '../../utils/formatDate';
import { placeText, RANKS, timeOf, UNKNOWN_PLACE, whenText } from '../../utils/programs';
import AppDialog from '../ui/AppDialog';
import AppInput from '../ui/AppInput';
import TimePicker from '../ui/TimePicker';
import ViewTabs from '../ui/ViewTabs';
import './life.css';

const DURATIONS = [[30, '30 minutes'], [60, '1 heure'], [90, '1 h 30'], [120, '2 heures'], [180, '3 heures'], [240, '4 heures'], [480, 'La journée']];
const RHYTHMS = [{ value: 'ONCE', label: 'Une seule fois' }, { value: 'WEEKLY', label: 'Chaque semaine' }, { value: 'MONTHLY', label: 'Chaque mois' }];
const ELSEWHERE = 'Ailleurs';
const BLANK = { title: '', frequency: 'ONCE', startsOn: null, endsOn: null, weekday: null, time: null, durationMinutes: 60, place: '' };
const rhythmOf = (frequency) => (['ONCE', 'WEEKLY'].includes(frequency) ? frequency : 'MONTHLY');

/**
 * Une activité du programme, dite comme on la raconte : quoi, quand, où.
 * year : { startsOn, endsOn } ou null quand la date choisit elle-même son année.
 * before : ce qui vient avant la première question (le groupe, dans l’agenda).
 */
export default function ActivityForm({ line, year, places, title, confirmLabel, before = null, busy, error, onSubmit, onClose }) {
  const [values, setValues] = useState(() => ({ ...BLANK, ...line, place: line?.place === UNKNOWN_PLACE ? '' : line?.place || '' }));
  const [other, setOther] = useState(() => Boolean(values.place) && !places.includes(values.place));
  const [problem, setProblem] = useState('');
  const change = (part) => { setProblem(''); setValues((current) => ({ ...current, ...part })); };
  const rhythm = rhythmOf(values.frequency);
  const once = rhythm === 'ONCE';
  const byDate = values.frequency === 'MONTHLY_DATE';
  const durations = DURATIONS.some(([minutes]) => minutes === values.durationMinutes) ? DURATIONS : [...DURATIONS, [values.durationMinutes, `${values.durationMinutes} minutes`]];
  const setRhythm = (next) => change({
    frequency: next === 'MONTHLY' ? 'FIRST_WEEKDAY' : next,
    weekday: next === 'ONCE' ? null : values.weekday || weekdayOf(values.startsOn),
    startsOn: next === 'ONCE' ? values.startsOn : null,
    endsOn: null,
  });
  const complete = !(byDate && !values.startsOn) && (once ? values.startsOn : true);

  const submit = () => {
    const place = values.place.trim();
    const [message, field] = [
      [!values.title.trim() && 'Écrivez le nom de l’activité.', 'line-title'],
      [byDate && !values.startsOn && 'Choisissez la première date.', 'line-date'],
      [other && !place && 'Écrivez le lieu.', 'line-place'],
      [!other && !place && 'Choisissez le lieu.', null],
      [values.endsOn && values.startsOn && values.endsOn < values.startsOn && 'La fin doit venir après le début.', null],
    ].find(([text]) => text) || [];
    if (message) { setProblem(message); if (field) document.getElementById(field)?.focus(); return; }
    onSubmit({ ...values, title: values.title.trim(), place, time: once && !values.startsOn ? null : values.time, version: line?.version || 0 });
  };

  return (
    <AppDialog open size="lg" title={title} confirmLabel={confirmLabel} busy={busy} onCancel={onClose} onConfirm={submit}>
      <div className="dialog-form activity-form">
        {before}
        <div className="form-field">
          <label htmlFor="line-title">Quoi ?</label>
          <AppInput id="line-title" maxLength={150} placeholder="Ex. Prière du groupe" value={values.title} onChange={(event) => change({ title: event.target.value })} />
        </div>
        <div className="form-field"><span className="field-label">Quand ?</span><ViewTabs label="Quand" options={RHYTHMS} value={rhythm} onChange={setRhythm} /></div>
        {once || byDate ? (
          <div className="form-field">
            <label htmlFor="line-date">{byDate ? 'Première date' : 'Date'} {once ? <span className="optional">(laissez vide si elle n’est pas fixée)</span> : null}</label>
            <AppInput id="line-date" type="date" min={year?.startsOn} max={year?.endsOn} value={values.startsOn || ''} onChange={(event) => change({ startsOn: event.target.value || null })} />
          </div>
        ) : null}
        {once ? null : (
          <div className="activity-when">
            {rhythm === 'MONTHLY' ? (
              <div className="form-field">
                <label htmlFor="line-rank">Lequel ?</label>
                <select id="line-rank" className="select" value={values.frequency} onChange={(event) => change({ frequency: event.target.value, startsOn: null, weekday: values.weekday || 'SATURDAY' })}>
                  {RANKS.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
                  <option value="MONTHLY_DATE">À la même date</option>
                </select>
              </div>
            ) : null}
            {byDate ? null : (
              <div className="form-field">
                <label htmlFor="line-day">Jour</label>
                <select id="line-day" className="select" value={values.weekday || ''} onChange={(event) => change({ weekday: event.target.value })}>
                  {Object.entries(DAYS).map(([value, label]) => <option key={value} value={value}>{label.charAt(0).toUpperCase() + label.slice(1)}</option>)}
                </select>
              </div>
            )}
          </div>
        )}
        {once && !values.startsOn ? null : <div className="form-field"><span className="field-label">À quelle heure ?</span><TimePicker label="Heure de l’activité" value={values.time?.slice(0, 5) || ''} onChange={(time) => change({ time })} /></div>}
        <div className="form-field">
          <span className="field-label">Où ?</span>
          <ViewTabs
            label="Où"
            options={[...places, ELSEWHERE].map((place) => ({ value: place, label: place }))}
            value={other ? ELSEWHERE : values.place || null}
            onChange={(place) => { setOther(place === ELSEWHERE); change({ place: place === ELSEWHERE ? '' : place }); }}
          />
          {other ? <AppInput id="line-place" className="activity-place" aria-label="Nom du lieu" maxLength={150} placeholder="Ex. Togoville" value={values.place} onChange={(event) => change({ place: event.target.value })} /> : null}
        </div>
        <details className="more">
          <summary>Plus d’options</summary>
          <div className="form-field">
            <label htmlFor="line-duration">Durée</label>
            <select id="line-duration" className="select" value={values.durationMinutes} onChange={(event) => change({ durationMinutes: Number(event.target.value) })}>
              {durations.map(([minutes, label]) => <option key={minutes} value={minutes}>{label}</option>)}
            </select>
          </div>
          {once || byDate ? null : <div className="form-field"><label htmlFor="line-from">Commence le <span className="optional">(sinon au début de l’année)</span></label><AppInput id="line-from" type="date" min={year?.startsOn} max={year?.endsOn} value={values.startsOn || ''} onChange={(event) => change({ startsOn: event.target.value || null })} /></div>}
          <div className="form-field"><label htmlFor="line-until">{once ? 'Dernier jour' : 'Finit le'} <span className="optional">{once ? '(si elle dure plusieurs jours)' : '(sinon à la fin de l’année)'}</span></label><AppInput id="line-until" type="date" min={values.startsOn || year?.startsOn} max={year?.endsOn} value={values.endsOn || ''} onChange={(event) => change({ endsOn: event.target.value || null })} /></div>
        </details>
        {complete ? (
          <p className="activity-recap" role="status">
            <strong>{[`${whenText({ ...values, weekday: values.weekday || 'MONDAY' })}${values.time ? ` à ${timeOf(values.time)}` : ''}`, placeText(values.place.trim())].filter(Boolean).join(', ')}</strong>
            {!once && year ? <span>Du {formatDate(values.startsOn || year.startsOn)} au {formatDate(values.endsOn || year.endsOn)}</span> : null}
          </p>
        ) : null}
        {problem || error ? <p className="alert-error" role="alert">{problem || error.message}</p> : null}
      </div>
    </AppDialog>
  );
}
