import React, { useState } from 'react';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import CheckLine from '../../../components/ui/CheckLine';
import PhoneField from '../../../components/ui/PhoneField';
import ViewTabs from '../../../components/ui/ViewTabs';
import { parseStoredPhone, validateOptionalPhone } from '../../../utils/phone';
import { USUAL_NAMES } from '../../../utils/pastoral';
import { GROUP_TYPES } from '../../../utils/programs';

/** Créer un groupe : son type, son nom, et la personne qui en répond. */
export default function GroupDialog({ group, save, onClose, onSaved }) {
  const [values, setValues] = useState(() => ({ kind: group?.kind || null, name: group?.name || '', leader: group?.leader || '', active: group?.active ?? true }));
  const [phone, setPhone] = useState(() => parseStoredPhone(group?.phone || ''));
  const [problem, setProblem] = useState('');
  const change = (part) => { setProblem(''); setValues((current) => ({ ...current, ...part })); };
  // Une chorale est aussi inscrite dans les équipes des messes : son type ne change plus.
  const types = GROUP_TYPES.filter(([kind]) => !group || (group.kind === 'CHOIR') === (kind === 'CHOIR'));
  const pickType = (kind) => change({ kind, ...(!values.name.trim() || Object.values(USUAL_NAMES).includes(values.name) ? { name: USUAL_NAMES[kind] || '' } : {}) });

  const submit = () => {
    const number = validateOptionalPhone(phone.countryIso, phone.national);
    const message = [
      !values.kind && 'Choisissez le type du groupe.',
      !values.name.trim() && 'Écrivez le nom du groupe.',
      !number.ok && number.message,
      phone.national && !values.leader.trim() && 'Écrivez aussi le nom du responsable.',
    ].find(Boolean);
    if (message) { setProblem(message); return; }
    const body = { ...values, name: values.name.trim(), leader: values.leader.trim() || null, phone: phone.national ? phone.e164 || number.e164 : null, version: group?.version || 0 };
    save.mutate([group ? `/groupes/${group.id}` : '/groupes', group ? 'PUT' : 'POST', body], { onSuccess: () => onSaved(body.name) });
  };

  return (
    <AppDialog open size="lg" title={group ? 'Modifier le groupe' : 'Ajouter un groupe'} confirmLabel={group ? 'Enregistrer' : 'Ajouter le groupe'} busy={save.isPending} onCancel={onClose} onConfirm={submit}>
      <div className="dialog-form">
        <div className="form-field"><span className="field-label">Type de groupe</span><ViewTabs label="Type de groupe" options={types.map(([value, label]) => ({ value, label }))} value={values.kind} onChange={pickType} /></div>
        <div className="form-field"><label htmlFor="group-name">Nom du groupe</label><AppInput id="group-name" maxLength={150} value={values.name} onChange={(event) => change({ name: event.target.value })} /></div>
        <div className="form-field"><label htmlFor="group-leader">Responsable <span className="optional">(si vous le connaissez)</span></label><AppInput id="group-leader" maxLength={150} autoComplete="off" value={values.leader} onChange={(event) => change({ leader: event.target.value })} /></div>
        <div className="form-field"><label htmlFor="group-phone-national">Son téléphone</label><PhoneField id="group-phone" countryIso={phone.countryIso} national={phone.national} onChange={(next) => { setProblem(''); setPhone(next); }} helpHint="Pour lui envoyer le lien de son programme. Il reste dans la paroisse." /></div>
        {group ? <CheckLine label="Groupe en activité" hint="Sinon il est rangé avec les anciens groupes." checked={values.active} onChange={(active) => change({ active })} /> : null}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}
