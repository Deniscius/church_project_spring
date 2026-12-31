import React, { useState } from 'react';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import TimePicker from '../../../components/ui/TimePicker';
import { usePastoral } from '../../../hooks/queries/usePastoral';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { ACTIVITY_STATES, repeatOptions, weekdayOf, yearFor } from '../../../utils/pastoral';
import CardDialog from './CardDialog';

const DURATIONS = [[30, '30 minutes'], [60, '1 heure'], [90, '1 h 30'], [120, '2 heures'], [180, '3 heures'], [240, '4 heures'], [480, 'La journée']];
const byWeekday = (frequency) => !['ONCE', 'MONTHLY_DATE'].includes(frequency);
const BLANK = {
  title: '', yearId: '', structureId: null, startsOn: null, endsOn: null, time: null, durationMinutes: 60, frequency: 'ONCE', weekday: null, afterCelebrationId: null, place: '', state: 'DRAFT', when: null,
};

/** Messes du jour choisi, pour une activité qui suit la messe. */
function MassField({ parishId, date, value, onChange }) {
  const { data, isFetching, error } = usePastoral(parishId, date, date, { placeholderData: undefined });
  const masses = data?.celebrations || [];
  if (error) return <p className="alert-error" role="alert">{error.message}</p>;
  if (isFetching && !data) return <p className="muted">Recherche des messes du jour…</p>;
  if (!masses.length) return <p className="due" role="status">Aucune messe ce jour-là. Choisissez une autre date ou une heure fixe.</p>;
  return (
    <div className="form-field">
      <label htmlFor="activity-mass">Quelle messe ?</label>
      <select id="activity-mass" className="select" value={value || ''} onChange={(event) => onChange(event.target.value || null)}>
        <option value="">Choisir</option>
        {masses.map((mass) => <option key={mass.id} value={mass.id}>{formatHeure(String(mass.startsAt).slice(11, 16))}, {mass.title}</option>)}
      </select>
    </div>
  );
}

export function ActivityForm({ parishId, data, card, imported, save, onClose }) {
  const whenOf = (values) => values.when || (values.afterCelebrationId ? 'MASS' : values.time ? 'TIME' : 'LATER');
  const year = (values) => (values.startsOn
    ? yearFor(data.years, values.startsOn, values.yearId)
    : data.years.find((item) => item.id === values.yearId) || data.years[0]);
  const check = (values) => [
    [!values.title.trim(), 'Écrivez le nom de l’activité.'],
    [!values.place.trim(), 'Écrivez le lieu.'],
    [!year(values), 'Cette date est en dehors des années pastorales. Ajoutez l’année dans « Années ».'],
    [values.startsOn && whenOf(values) === 'TIME' && !values.time, 'Choisissez l’heure.'],
    [values.startsOn && whenOf(values) === 'MASS' && !values.afterCelebrationId, 'Choisissez la messe.'],
    [values.startsOn && values.frequency !== 'ONCE' && !values.endsOn, 'Indiquez jusqu’à quand l’activité se répète.'],
    [values.endsOn && values.startsOn && values.endsOn < values.startsOn, 'La fin doit venir après le début.'],
  ].find(([test]) => test)?.[1];
  const prepare = ({ when: _when, ...values }) => {
    const mode = whenOf({ ..._when ? { when: _when } : {}, ...values });
    const dated = Boolean(values.startsOn);
    const after = dated && mode === 'MASS';
    const frequency = dated && !after ? values.frequency : 'ONCE';
    return {
      ...values,
      yearId: year(values).id,
      endsOn: dated && !after ? values.endsOn : null,
      time: dated && mode === 'TIME' ? values.time : null,
      afterCelebrationId: after ? values.afterCelebrationId : null,
      frequency,
      weekday: byWeekday(frequency) ? values.weekday || weekdayOf(values.startsOn) : null,
    };
  };

  return (
    <CardDialog kind="ACTIVITY" card={card} imported={imported} start={BLANK} title={card?.id ? 'Modifier l’activité' : 'Ajouter une activité'} check={check} prepare={prepare} save={save} onClose={onClose}>
      {(values, change) => {
        const mode = whenOf(values);
        const repeated = values.frequency !== 'ONCE';
        const durations = DURATIONS.some(([minutes]) => minutes === values.durationMinutes) ? DURATIONS : [...DURATIONS, [values.durationMinutes, `${values.durationMinutes} minutes`]];
        return (
          <>
            <div className="form-field"><label htmlFor="activity-title">Activité</label><AppInput id="activity-title" maxLength={150} placeholder="Ex. Réunion des catéchistes" value={values.title} onChange={(event) => change({ title: event.target.value })} /></div>
            <div className="form-field"><label htmlFor="activity-place">Lieu</label><AppInput id="activity-place" maxLength={150} placeholder="Ex. Salle paroissiale" value={values.place} onChange={(event) => change({ place: event.target.value })} /></div>
            <div className="form-field">
              <label htmlFor="activity-date">Date <span className="optional">(laissez vide si elle n’est pas fixée)</span></label>
              <AppInput id="activity-date" type="date" value={values.startsOn || ''} onChange={(event) => change({ startsOn: event.target.value || null, afterCelebrationId: null, weekday: null })} />
            </div>
            {values.startsOn ? (
              <>
                <div className="form-field">
                  <label htmlFor="activity-when">Heure</label>
                  <select id="activity-when" className="select" value={mode} onChange={(event) => change({ when: event.target.value })}>
                    <option value="LATER">Pas encore fixée</option>
                    <option value="TIME">À une heure précise</option>
                    <option value="MASS">Après une messe</option>
                  </select>
                </div>
                {mode === 'TIME' ? <TimePicker label="Heure de l’activité" value={values.time?.slice(0, 5) || ''} onChange={(time) => change({ time })} /> : null}
                {mode === 'MASS' ? <MassField parishId={parishId} date={values.startsOn} value={values.afterCelebrationId} onChange={(afterCelebrationId) => change({ afterCelebrationId })} /> : (
                  <div className="form-field">
                    <label htmlFor="activity-repeat">Répétition</label>
                    <select id="activity-repeat" className="select" value={values.frequency} onChange={(event) => change({ frequency: event.target.value })}>
                      {repeatOptions(values.startsOn, values.weekday).filter(({ value }) => !['SECOND_WEEKDAY', 'THIRD_WEEKDAY'].includes(value) || value === values.frequency).map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
                    </select>
                  </div>
                )}
                {repeated && mode !== 'MASS' ? <div className="form-field"><label htmlFor="activity-until">Jusqu’au</label><AppInput id="activity-until" type="date" min={values.startsOn} value={values.endsOn || ''} onChange={(event) => change({ endsOn: event.target.value || null })} /></div> : null}
              </>
            ) : null}
            <details className="more">
              <summary>Plus d’options</summary>
              <div className="form-field">
                <label htmlFor="activity-group">Groupe organisateur <span className="optional">(facultatif)</span></label>
                <select id="activity-group" className="select" value={values.structureId || ''} onChange={(event) => change({ structureId: event.target.value || null })}>
                  <option value="">Aucun</option>
                  {data.structures.filter((group) => group.values.active || group.id === values.structureId).map((group) => <option key={group.id} value={group.id}>{group.values.name}</option>)}
                </select>
              </div>
              <div className="form-field">
                <label htmlFor="activity-duration">Durée prévue</label>
                <select id="activity-duration" className="select" value={values.durationMinutes} onChange={(event) => change({ durationMinutes: Number(event.target.value) })}>
                  {durations.map(([minutes, label]) => <option key={minutes} value={minutes}>{label}</option>)}
                </select>
              </div>
              {values.startsOn && !repeated && mode !== 'MASS' ? <div className="form-field"><label htmlFor="activity-end">Dernier jour <span className="optional">(si elle dure plusieurs jours)</span></label><AppInput id="activity-end" type="date" min={values.startsOn} value={values.endsOn || ''} onChange={(event) => change({ endsOn: event.target.value || null })} /></div> : null}
            </details>
          </>
        );
      }}
    </CardDialog>
  );
}

const ACTIONS = {
  CONFIRMED: { verb: 'Confirmer l’activité', text: 'Elle sera annoncée comme certaine dans l’agenda de la paroisse.' },
  CANCELLED: { verb: 'Annuler l’activité', text: 'Elle restera dans l’agenda avec la mention « Annulée ».' },
  DRAFT: { verb: 'Remettre à confirmer', text: 'Vous pourrez de nouveau la modifier.' },
};

export function ActivityDetails({ data, card, canEdit, canPublish, save, onEdit, onClose }) {
  const [asked, setAsked] = useState(null);
  const values = card.values;
  const group = data.structures.find((item) => item.id === values.structureId)?.values.name;
  const next = values.state === 'DRAFT' ? 'CONFIRMED' : 'DRAFT';
  const repeat = values.frequency === 'ONCE' ? '' : repeatOptions(values.startsOn, values.weekday).find((option) => option.value === values.frequency).label;
  const facts = [
    ['Date', values.startsOn ? majuscule(formatJour(values.startsOn)) : 'À fixer'],
    ['Heure', values.time ? formatHeure(values.time) : values.afterCelebrationId ? 'Après la messe' : 'À préciser'],
    ['Répétition', repeat],
    [repeat ? 'Jusqu’au' : 'Dernier jour', values.endsOn ? formatJour(values.endsOn) : ''],
    ['Lieu', values.place],
    ['Groupe', group],
    ['État', ACTIVITY_STATES[values.state]],
  ].filter(([, value]) => value);
  const apply = (state) => save.mutate([`/activites/${card.id}/statut`, 'PUT', { version: card.version, state }]);
  const possible = canPublish && (next !== 'CONFIRMED' || values.startsOn);

  if (asked) {
    return (
      <AppDialog open title={`${ACTIONS[asked].verb} ?`} confirmLabel={`Oui, ${ACTIONS[asked].verb.split(' ')[0].toLocaleLowerCase('fr')}`} cancelLabel="Revenir" danger busy={save.isPending} onCancel={() => setAsked(null)} onConfirm={() => apply(asked)}>
        <p>{ACTIONS[asked].text}</p>
        {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      </AppDialog>
    );
  }
  return (
    <AppDialog open title={values.title} confirmLabel={ACTIONS[next].verb} cancelLabel="Fermer" hideConfirm={!possible} busy={save.isPending} onCancel={onClose} onConfirm={() => apply(next)}>
      <dl className="facts">{facts.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl>
      {values.state === 'DRAFT' && !values.startsOn && canPublish ? <p className="muted">Fixez une date pour pouvoir la confirmer.</p> : null}
      {values.state === 'DRAFT' && !canPublish ? <p className="muted">Le curé, un vicaire ou l’administrateur confirme les activités.</p> : null}
      {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      <div className="button-row">
        {canEdit && values.state === 'DRAFT' ? <button type="button" className="text-action" onClick={onEdit}>Modifier</button> : null}
        {canPublish && values.state !== 'CANCELLED' ? <button type="button" className="text-action danger" onClick={() => { save.reset(); setAsked('CANCELLED'); }}>Annuler l’activité</button> : null}
      </div>
    </AppDialog>
  );
}
