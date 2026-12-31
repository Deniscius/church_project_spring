import React, { useState } from 'react';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import ChoiceList from '../../../components/ui/ChoiceList';
import { useLiturgySave } from '../../../hooks/queries/useLiturgy';
import { NEEDS } from '../../../utils/liturgy';

const newCode = () => `S_${crypto.randomUUID().replaceAll('-', '').toUpperCase()}`;

export default function ServicesTab({ parishId, roles, editable }) {
  const [draft, setDraft] = useState(null);
  const [problem, setProblem] = useState('');
  const save = useLiturgySave(parishId, { onSuccess: () => setDraft(null) });
  const open = (role) => { save.reset(); setProblem(''); setDraft(role); };
  const submit = () => {
    if (!draft.label.trim()) { setProblem('Donnez un nom à ce service.'); return; }
    save.mutate([['/roles', 'PUT', { code: draft.code, label: draft.label.trim(), need: draft.need }]]);
  };

  return (
    <>
      <p>Les services de votre paroisse, et quand il faut quelqu’un pour chacun.</p>
      <ul className="rows">
        {roles.map((role) => (
          <li key={role.code} className="row-item">
            <div><p>{role.label}</p><small>{NEEDS.find((need) => need.value === role.need)?.label}</small></div>
            {editable ? <button type="button" className="text-action" aria-label={`Modifier ${role.label}`} onClick={() => open({ ...role })}>Modifier</button> : null}
          </li>
        ))}
      </ul>
      {editable ? <div><AppButton variant="secondary" onClick={() => open({ code: newCode(), label: '', need: 'OPTIONAL', isNew: true })}>Ajouter un service</AppButton></div> : null}
      <AppDialog
        open={Boolean(draft)}
        title={draft?.isNew ? 'Ajouter un service' : 'Modifier ce service'}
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
        {draft?.code === 'CELEBRANT' ? null : (
          <ChoiceList legend="Quand faut-il quelqu’un ?" options={NEEDS} value={draft?.need} onChange={(need) => setDraft({ ...draft, need })} />
        )}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </AppDialog>
    </>
  );
}
