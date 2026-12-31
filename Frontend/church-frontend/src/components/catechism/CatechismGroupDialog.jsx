import React, { useState } from 'react';
import { PATHS, pathYears, stepName } from '../../utils/catechism';
import { DAYS } from '../../utils/pastoral';
import AppDialog from '../ui/AppDialog';
import AppInput from '../ui/AppInput';
import CheckLine from '../ui/CheckLine';
import TimePicker from '../ui/TimePicker';
import ViewTabs from '../ui/ViewTabs';

const ELSEWHERE = 'Ailleurs';
const WEEK = Object.entries(DAYS).map(([value, label]) => ({ value, label: label.charAt(0).toUpperCase() + label.slice(1) }));

/** Un groupe de catéchèse : son année de parcours, puis quand, où et avec qui. */
export default function CatechismGroupDialog({ group, year, settings, places, teachers, save, onClose, onSaved, onRemove }) {
  const [values, setValues] = useState(() => ({ path: 'COMMUNION', step: 1, name: '', weekday: 'SATURDAY', time: null, durationMinutes: 60, place: '', version: 0, ...group, teachers: (group?.teachers || []).map(({ id }) => id) }));
  const [other, setOther] = useState(() => Boolean(values.place) && !places.includes(values.place));
  const [problem, setProblem] = useState('');
  const change = (part) => { setProblem(''); setValues((current) => ({ ...current, ...part })); };
  const years = pathYears(settings, values.path);
  const submit = () => {
    if (other && !values.place.trim()) { setProblem('Écrivez le lieu.'); document.getElementById('kt-place')?.focus(); return; }
    const body = {
      path: values.path, step: values.step, name: values.name.trim() || null, weekday: values.time ? values.weekday : null, time: values.time || null,
      durationMinutes: values.durationMinutes, place: values.place?.trim() || null, teachers: values.teachers, version: values.version,
    };
    save.mutate([group ? `/groupes/${group.id}` : `/groupes?annee=${year}`, group ? 'PUT' : 'POST', body], { onSuccess: onSaved });
  };
  return (
    <AppDialog open size="lg" title={group ? 'Modifier le groupe' : 'Ajouter un groupe'} confirmLabel={group ? 'Enregistrer' : 'Ajouter le groupe'} busy={save.isPending} onCancel={onClose} onConfirm={submit}>
      <div className="dialog-form">
        <div className="form-field"><span className="field-label">Parcours</span><ViewTabs label="Parcours" options={PATHS.map(([value, , label]) => ({ value, label }))} value={values.path} onChange={(path) => change({ path, step: 1 })} /></div>
        {years > 1 ? <div className="form-field"><span className="field-label">Année</span><ViewTabs label="Année du parcours" options={Array.from({ length: years }, (_, i) => ({ value: i + 1, label: stepName(i + 1) }))} value={values.step} onChange={(step) => change({ step })} /></div> : null}
        <div className="form-field"><label htmlFor="kt-day">Jour</label><select id="kt-day" className="select" value={values.weekday || 'SATURDAY'} onChange={(event) => change({ weekday: event.target.value })}>{WEEK.map(({ value, label }) => <option key={value} value={value}>{label}</option>)}</select></div>
        <div className="form-field"><span className="field-label">Heure <span className="optional">(si elle est fixée)</span></span><TimePicker label="Heure de la rencontre" value={values.time?.slice(0, 5) || ''} onChange={(time) => change({ time, weekday: values.weekday || 'SATURDAY' })} /></div>
        <div className="form-field">
          <span className="field-label">Lieu</span>
          <ViewTabs label="Lieu" options={[...places, ELSEWHERE].map((place) => ({ value: place, label: place }))} value={other ? ELSEWHERE : values.place || null} onChange={(place) => { setOther(place === ELSEWHERE); change({ place: place === ELSEWHERE ? '' : place }); }} />
          {other ? <AppInput id="kt-place" aria-label="Nom du lieu" maxLength={120} placeholder="Ex. Salle 2" value={values.place} onChange={(event) => change({ place: event.target.value })} /> : null}
        </div>
        <div className="form-field">
          <span className="field-label">Catéchistes</span>
          {teachers.length ? teachers.map(({ id, name }) => <CheckLine key={id} label={name} checked={values.teachers.includes(id)} onChange={(on) => change({ teachers: on ? [...values.teachers, id] : values.teachers.filter((known) => known !== id) })} />) : <p className="muted">Ajoutez-les d’abord dans l’onglet « Catéchistes ».</p>}
        </div>
        <div className="form-field"><label htmlFor="kt-name">Nom <span className="optional">(utile s’il y a deux groupes de la même année)</span></label><AppInput id="kt-name" maxLength={80} placeholder="Ex. 1re année, groupe A" value={values.name} onChange={(event) => change({ name: event.target.value })} /></div>
        {onRemove ? <button type="button" className="text-action danger" onClick={onRemove}>Supprimer ce groupe</button> : null}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}
