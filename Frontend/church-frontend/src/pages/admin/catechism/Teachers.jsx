import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import CheckLine from '../../../components/ui/CheckLine';
import LoadError from '../../../components/ui/LoadError';
import PhoneField from '../../../components/ui/PhoneField';
import RowButton from '../../../components/ui/RowButton';
import { PERMISSIONS, ROLES } from '../../../constants/roles';
import { useCatechism, useCatechismSave } from '../../../hooks/queries/useCatechism';
import { usePermissions } from '../../../hooks/usePermissions';
import { parseStoredPhone, validateOptionalPhone } from '../../../utils/phone';

function TeacherDialog({ teacher, save, canGiveAccess, onClose }) {
  const navigate = useNavigate();
  const [name, setName] = useState(teacher?.name || '');
  const [phone, setPhone] = useState(() => parseStoredPhone(teacher?.phone || ''));
  const [active, setActive] = useState(teacher?.active ?? true);
  const [problem, setProblem] = useState('');
  const submit = () => {
    const number = validateOptionalPhone(phone.countryIso, phone.national);
    const message = !name.trim() ? 'Écrivez le nom.' : number.ok ? '' : number.message;
    if (message) { setProblem(message); return; }
    save.mutate([teacher ? `/catechistes/${teacher.id}` : '/catechistes', teacher ? 'PUT' : 'POST', { name: name.trim(), phone: phone.national ? phone.e164 || number.e164 : null, active, version: teacher?.version || 0 }], { onSuccess: onClose });
  };
  const giveAccess = () => {
    const [prenom, ...nom] = teacher.name.split(' ');
    navigate('/admin/equipe/nouveau', { state: { person: { prenom, nom: nom.join(' '), telephone: teacher.phone || '', role: ROLES.CATECHISTE } } });
  };
  return (
    <AppDialog open title={teacher ? teacher.name : 'Ajouter un catéchiste'} confirmLabel={teacher ? 'Enregistrer' : 'Ajouter'} busy={save.isPending} onCancel={onClose} onConfirm={submit}>
      <div className="dialog-form">
        <div className="form-field"><label htmlFor="teacher-name">Prénom et nom</label><AppInput id="teacher-name" maxLength={150} autoComplete="off" value={name} onChange={(event) => { setProblem(''); setName(event.target.value); }} /></div>
        <div className="form-field"><label htmlFor="teacher-phone-national">Téléphone</label><PhoneField id="teacher-phone" countryIso={phone.countryIso} national={phone.national} onChange={(next) => { setProblem(''); setPhone(next); }} /></div>
        {teacher ? <CheckLine label="Catéchiste cette année" hint="Sinon la personne est rangée avec les anciens et ses groupes attendent quelqu’un d’autre." checked={active} onChange={setActive} /> : null}
        {teacher?.account ? <p className="muted">Fait l’appel avec son propre compte.</p> : null}
        {teacher && !teacher.account && canGiveAccess ? <button type="button" className="text-action" onClick={giveAccess}>Lui ouvrir un compte pour faire l’appel</button> : null}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}

export default function Teachers({ parishId, adding, onAdded }) {
  const { has } = usePermissions();
  const [opened, setOpened] = useState(null);
  const dialog = adding ? { teacher: null } : opened;
  const { data, error, isLoading, refetch } = useCatechism(parishId, '/catechistes');
  const save = useCatechismSave(parishId);
  const open = (teacher) => { save.reset(); setOpened({ teacher }); };
  const close = () => { save.reset(); setOpened(null); onAdded(); };
  const line = (teacher) => (
    <RowButton key={teacher.id} className="group-line" onClick={() => open(teacher)}>
      <span><strong>{teacher.name}</strong><small>{teacher.account ? 'Fait l’appel sur son téléphone' : 'Sans compte'}</small></span>
      {teacher.active ? <span className={`row-side${teacher.groups.length ? '' : ' due'}`}>{teacher.groups.join(' ; ') || 'Sans groupe'}</span> : null}
    </RowButton>
  );
  const former = (data || []).filter(({ active }) => !active);
  const current = (data || []).filter(({ active }) => active);
  return (
    <>
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les catéchistes.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !current.length ? <p className="muted" role="status">Aucun catéchiste pour l’instant.</p> : null}
      {current.length ? <ul className="rows">{current.map(line)}</ul> : null}
      {former.length ? <details className="more"><summary>Anciens catéchistes ({former.length})</summary><ul className="rows">{former.map(line)}</ul></details> : null}
      {dialog ? <TeacherDialog teacher={dialog.teacher} save={save} canGiveAccess={has(PERMISSIONS.USER_MANAGE)} onClose={close} /> : null}
    </>
  );
}
