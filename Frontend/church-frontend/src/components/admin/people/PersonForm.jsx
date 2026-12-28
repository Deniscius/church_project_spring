import React, { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ROUTES } from '../../../constants/routes';
import { usePlatformSave } from '../../../hooks/queries/usePlatform';
import { userService } from '../../../services/user.service';
import { formatRole } from '../../../utils/roleMapper';
import { personName } from '../../../utils/teamRoles';
import AppButton from '../../ui/AppButton';
import AppDialog from '../../ui/AppDialog';
import CheckLine from '../../ui/CheckLine';
import ChoiceList from '../../ui/ChoiceList';

/** Rôle et accès d’une personne ; le reste lui appartient. children : lignes ajoutées à la fiche. */
export default function PersonForm({ person, jobs, isSelf, backTo, removeLabel, removeTitle, removedText, children }) {
  const navigate = useNavigate();
  const [role, setRole] = useState(person.role);
  const [active, setActive] = useState(person.isActive !== false);
  const [removing, setRemoving] = useState(false);
  const save = usePlatformSave();
  const run = (action, info) => save.mutate(action, () => navigate(backTo, { state: { info } }));
  const name = personName(person);
  const choices = jobs.some((job) => job.value === person.role) ? jobs : [{ value: person.role, label: formatRole(person.role) }, ...jobs];

  return (
    <form
      className="page-form"
      onSubmit={(event) => {
        event.preventDefault();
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
        }), `${name} : modification enregistrée.`);
      }}
    >
      <dl className="facts">
        <div><dt>Identifiant</dt><dd>{person.username}</dd></div>
        {person.email ? <div><dt>E-mail</dt><dd><a className="linkish" href={`mailto:${person.email}`}>{person.email}</a></dd></div> : null}
        {person.telephone ? <div><dt>Téléphone</dt><dd><a className="linkish" href={`tel:${person.telephone}`}>{person.telephone}</a></dd></div> : null}
        {children}
      </dl>
      {isSelf ? <p>Votre nom, votre téléphone et votre mot de passe se changent dans <Link className="linkish" to={ROUTES.PROFILE}>votre profil</Link>.</p> : null}
      <ChoiceList legend="Rôle" options={choices} value={role} onChange={setRole} />
      {isSelf ? null : <CheckLine label="Peut se connecter" checked={active} onChange={setActive} />}
      {save.error && !removing ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      <div className="button-row">
        <AppButton type="submit" loading={save.isPending}>Enregistrer</AppButton>
        {isSelf ? null : <button type="button" className="text-action danger" onClick={() => { save.reset(); setRemoving(true); }}>{removeLabel}</button>}
      </div>
      <AppDialog
        open={removing}
        title={removeTitle}
        confirmLabel="Oui, retirer"
        cancelLabel="Revenir"
        danger
        busy={save.isPending}
        onCancel={() => setRemoving(false)}
        onConfirm={() => run(() => userService.delete(person.publicId), removedText)}
      >
        <p>Cette personne ne pourra plus se connecter. Ce qu’elle a enregistré est gardé.</p>
        {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      </AppDialog>
    </form>
  );
}
