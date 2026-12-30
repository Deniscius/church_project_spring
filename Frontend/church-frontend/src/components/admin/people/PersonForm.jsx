import React, { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ROLES } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { usePlatformSave } from '../../../hooks/queries/usePlatform';
import { userService } from '../../../services/user.service';
import { formatRole } from '../../../utils/roleMapper';
import { personName } from '../../../utils/teamRoles';
import AppButton from '../../ui/AppButton';
import AppDialog from '../../ui/AppDialog';
import CheckLine from '../../ui/CheckLine';
import ChoiceList from '../../ui/ChoiceList';
import InternFields from './InternFields';

/**
 * Rôle et accès d’une personne ; le reste lui appartient.
 * removal : { label, title, text, confirm, action, done }, fin de l’accès ou du compte.
 * readOnly : la personne n’a plus de paroisse, il n’y a rien à régler. children : lignes ajoutées à la fiche.
 */
export default function PersonForm({ person, jobs, isSelf, backTo, removal, readOnly = false, children }) {
  const navigate = useNavigate();
  const [role, setRole] = useState(person.role);
  const [active, setActive] = useState(person.isActive !== false);
  const [stageFin, setStageFin] = useState(person.stageFin || null);
  const [problem, setProblem] = useState('');
  const [removing, setRemoving] = useState(false);
  const save = usePlatformSave();
  const run = (action, info) => save.mutate(action, () => navigate(backTo, { state: { info } }));
  const name = personName(person);
  const canBeIntern = role === ROLES.SECRETAIRE;
  const choices = jobs.some((job) => job.value === person.role) ? jobs : [{ value: person.role, label: formatRole(person.role) }, ...jobs];

  return (
    <form
      className="page-form"
      onSubmit={(event) => {
        event.preventDefault();
        if (canBeIntern && stageFin === '') { setProblem('Choisissez le dernier jour du stage.'); return; }
        setProblem('');
        run(() => userService.update(person.publicId, {
          nom: person.nom || '',
          prenom: person.prenom || '',
          username: person.username || '',
          email: person.email || '',
          telephone: person.telephone || '',
          password: '',
          role,
          isActive: isSelf || active,
          isGlobal: Boolean(person.isGlobal),
          stageFin: canBeIntern ? stageFin : null,
        }), `${name} : modification enregistrée.`);
      }}
    >
      <dl className="facts">
        <div><dt>Identifiant</dt><dd>{person.username}</dd></div>
        {person.email ? <div><dt>E-mail</dt><dd><a className="linkish" href={`mailto:${person.email}`}>{person.email}</a>{person.emailVerified ? null : <small>Pas encore confirmée</small>}</dd></div> : null}
        {person.telephone ? <div><dt>Téléphone</dt><dd><a className="linkish" href={`tel:${person.telephone}`}>{person.telephone}</a></dd></div> : null}
        {children}
      </dl>
      {isSelf ? <p>Votre nom, votre téléphone, votre e-mail et votre mot de passe se changent dans <Link className="linkish" to={ROUTES.PROFILE}>votre profil</Link>.</p> : null}
      {readOnly ? null : <ChoiceList legend="Rôle" options={choices} value={role} onChange={setRole} />}
      {canBeIntern && !isSelf && !readOnly ? <InternFields value={stageFin} onChange={(value) => { setProblem(''); setStageFin(value); }} /> : null}
      {isSelf || readOnly ? null : <CheckLine label="Peut se connecter" checked={active} onChange={setActive} />}
      {problem || (save.error && !removing) ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row">
        {readOnly ? null : <AppButton type="submit" loading={save.isPending}>Enregistrer</AppButton>}
        {isSelf ? null : <button type="button" className="text-action danger" onClick={() => { save.reset(); setRemoving(true); }}>{removal.label}</button>}
      </div>
      <AppDialog
        open={removing}
        title={removal.title}
        confirmLabel={removal.confirm}
        cancelLabel="Revenir"
        danger
        busy={save.isPending}
        onCancel={() => setRemoving(false)}
        onConfirm={() => run(removal.action, removal.done)}
      >
        <p>{removal.text}</p>
        {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      </AppDialog>
    </form>
  );
}
