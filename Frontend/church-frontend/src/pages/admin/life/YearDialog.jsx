import React, { useState } from 'react';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';

/** L’année que couvrent les programmes, et la date avant laquelle les groupes les remettent. */
export default function YearDialog({ year, save, onClose }) {
  const [values, setValues] = useState(year);
  const [problem, setProblem] = useState('');
  const field = (name) => ({ value: values[name] || '', onChange: (event) => { setProblem(''); setValues({ ...values, [name]: event.target.value || null }); } });
  const submit = () => {
    if (!values.name?.trim() || !values.startsOn || !values.endsOn) { setProblem('Indiquez le nom, le début et la fin de l’année.'); return; }
    save.mutate([year.id ? `/annees/${year.id}` : '/annees', year.id ? 'PUT' : 'POST', { name: values.name.trim(), startsOn: values.startsOn, endsOn: values.endsOn, dueOn: values.dueOn, version: year.version }], { onSuccess: onClose });
  };
  return (
    <AppDialog open title={year.id ? 'Modifier l’année' : 'Préparer une année'} confirmLabel="Enregistrer" busy={save.isPending} onCancel={onClose} onConfirm={submit}>
      <div className="dialog-form">
        <div className="form-field"><label htmlFor="year-name">Nom</label><AppInput id="year-name" maxLength={150} {...field('name')} /></div>
        <div className="activity-when">
          <div className="form-field"><label htmlFor="year-from">Début</label><AppInput id="year-from" type="date" {...field('startsOn')} /></div>
          <div className="form-field"><label htmlFor="year-to">Fin</label><AppInput id="year-to" type="date" {...field('endsOn')} /></div>
        </div>
        <div className="form-field"><label htmlFor="year-due">Programmes à remettre avant le <span className="optional">(facultatif)</span></label><AppInput id="year-due" type="date" {...field('dueOn')} /></div>
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}
