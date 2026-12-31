import React, { useState } from 'react';
import AppButton from '../../../../components/ui/AppButton';
import AppDialog from '../../../../components/ui/AppDialog';
import AppInput from '../../../../components/ui/AppInput';
import { useLiturgySave } from '../../../../hooks/queries/useLiturgy';

const newCode = () => `S_${crypto.randomUUID().replaceAll('-', '').toUpperCase()}`;

export default function ServicesTab({ parishId, roles, editable }) {
  const [draft, setDraft] = useState(null);
  const [problem, setProblem] = useState('');
  const save = useLiturgySave(parishId, { onSuccess: () => setDraft(null) });
  const open = (role) => { save.reset(); setProblem(''); setDraft(role); };
  const submit = () => {
    if (!draft.label.trim()) { setProblem('Donnez un nom à ce service.'); return; }
    save.mutate([['/roles', 'PUT', { code: draft.code, label: draft.label.trim() }]]);
  };

  return (
    <>
      <p>Les services à remplir pour former une équipe.</p>
      <ul className="rows">
        {roles.map((role) => (
          <li key={role.code} className="row-item">
            <div><p>{role.label}</p></div>
            {editable ? <button type="button" className="text-action" aria-label={`Renommer ${role.label}`} onClick={() => open({ ...role })}>Renommer</button> : null}
          </li>
        ))}
      </ul>
      {editable ? <div><AppButton variant="secondary" onClick={() => open({ code: newCode(), label: '', isNew: true })}>Ajouter un service</AppButton></div> : null}
      <AppDialog
        open={Boolean(draft)}
        title={draft?.isNew ? 'Ajouter un service' : 'Renommer ce service'}
        confirmLabel={draft?.isNew ? 'Ajouter' : 'Enregistrer'}
        cancelLabel="Revenir"
        busy={save.isPending}
        onCancel={() => setDraft(null)}
        onConfirm={submit}
      >
        <div className="form-field">
          <label htmlFor="service-name">Nom du service</label>
          <AppInput id="service-name" maxLength={100} value={draft?.label || ''} onChange={(event) => setDraft({ ...draft, label: event.target.value })} />
        </div>
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </AppDialog>
    </>
  );
}
