import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { usePlatformSave } from '../../../hooks/queries/usePlatform';
import { ROLES } from '../../../constants/roles';
import { userService } from '../../../services/user.service';
import { emailError } from '../../../utils/email';
import { formatDate } from '../../../utils/formatDate';
import { PARISH_JOBS, isPlatformRole, jobTitle, randomPassword, usualUsername } from '../../../utils/teamRoles';
import AppButton from '../../ui/AppButton';
import AppInput from '../../ui/AppInput';
import EmailInput from '../../ui/EmailInput';
import AppSelect from '../../ui/AppSelect';
import ChoiceList from '../../ui/ChoiceList';
import InternFields from './InternFields';

/**
 * Ouvre un compte, puis affiche une seule fois ce qu’il faut remettre à la personne.
 * parishes : paroisses au choix ; sans cette liste, la paroisse est celle de parishId.
 * start : ce que l’on sait déjà de la personne.
 */
export default function NewPersonForm({ jobs = PARISH_JOBS, parishId = '', parishes = null, backTo, submitLabel, start = {} }) {
  const [form, setForm] = useState({ prenom: '', nom: '', telephone: '', email: '', username: '', password: '', role: jobs[0].value, parishId, stageFin: null, ...start });
  const [problem, setProblem] = useState('');
  const [created, setCreated] = useState(null);
  const save = usePlatformSave();
  const set = (values) => { setProblem(''); setForm((current) => ({ ...current, ...values })); };
  const change = (name) => (event) => set({ [name]: event.target.value });
  const username = form.username.trim() || usualUsername(form);
  const isGlobal = isPlatformRole(form.role);
  const canBeIntern = form.role === ROLES.SECRETAIRE;

  const submit = (event) => {
    event.preventDefault();
    const missing = [
      [form.prenom.trim().length < 2, 'Écrivez le prénom.'],
      [form.nom.trim().length < 2, 'Écrivez le nom.'],
      [!isGlobal && !form.parishId, 'Choisissez la paroisse.'],
      [canBeIntern && form.stageFin === '', 'Choisissez le dernier jour du stage.'],
      [!/^[A-Za-z0-9._-]{3,100}$/.test(username), 'L’identifiant contient au moins 3 lettres ou chiffres, sans espace ni accent.'],
      [emailError(form.email), emailError(form.email)],
      [form.password.length < 8, 'Le mot de passe contient au moins 8 caractères.'],
    ].find(([test]) => test);
    setProblem(missing ? missing[1] : '');
    if (missing) return;
    save.mutate(() => userService.create({
      nom: form.nom.trim(),
      prenom: form.prenom.trim(),
      username,
      email: form.email.trim(),
      telephone: form.telephone.trim(),
      password: form.password,
      role: form.role,
      isActive: true,
      isGlobal,
      stageFin: canBeIntern ? form.stageFin : null,
      paroisses: isGlobal ? [] : [{ paroisseId: form.parishId, roleParoisse: jobTitle(form.role) }],
    }), (user) => setCreated({ ...user, password: form.password }));
  };

  if (created) {
    return (
      <div className="page-form">
        <p className="alert-success" role="status">{created.prenom || form.prenom} peut maintenant se connecter.</p>
        <p>Donnez-lui ces informations en privé. Le mot de passe ne sera plus affiché.</p>
        <dl className="facts">
          <div><dt>Identifiant</dt><dd>{created.username || username}</dd></div>
          <div><dt>Mot de passe</dt><dd>{created.password}</dd></div>
          {created.stageFin ? <div><dt>Accès</dt><dd>Jusqu’au {formatDate(created.stageFin)}</dd></div> : null}
          {created.email ? <div><dt>E-mail</dt><dd>{created.email}</dd></div> : null}
        </dl>
        <p>{created.email ? 'À sa première connexion, Missanye lui demandera de confirmer cette adresse avec un code.' : 'À sa première connexion, Missanye lui proposera d’ajouter son adresse e-mail.'}</p>
        <div className="button-row"><Link className="btn btn-primary" to={backTo}>C’est noté</Link></div>
      </div>
    );
  }
  return (
    <form className="page-form" onSubmit={submit}>
      <div className="field-pair">
        <div className="form-field"><label htmlFor="team-first">Prénom</label><AppInput id="team-first" maxLength={150} autoComplete="off" value={form.prenom} onChange={change('prenom')} /></div>
        <div className="form-field"><label htmlFor="team-last">Nom</label><AppInput id="team-last" maxLength={100} autoComplete="off" value={form.nom} onChange={change('nom')} /></div>
      </div>
      <ChoiceList legend="Son rôle" options={jobs} value={form.role} onChange={(role) => set({ role })} />
      {canBeIntern ? <InternFields value={form.stageFin} onChange={(stageFin) => set({ stageFin })} /> : null}
      {parishes && !isGlobal ? (
        <div className="form-field">
          <label htmlFor="team-parish">Sa paroisse</label>
          <AppSelect
            id="team-parish"
            searchable
            searchPlaceholder="Nom ou doyenné"
            placeholder="Choisir…"
            value={form.parishId}
            onChange={(value) => set({ parishId: value })}
            options={parishes.map((parish) => ({ value: parish.publicId, label: [parish.nom, parish.doyenneNom].filter(Boolean).join(', ') }))}
          />
        </div>
      ) : null}
      <div className="form-field">
        <label htmlFor="team-username">Identifiant de connexion</label>
        <AppInput id="team-username" maxLength={100} autoComplete="off" autoCapitalize="none" spellCheck={false} placeholder={usualUsername(form)} aria-describedby="team-username-hint" value={form.username} onChange={change('username')} />
        <small id="team-username-hint">{username ? `Ce sera « ${username} ». Il ne changera plus.` : 'Formé avec le prénom et le nom.'}</small>
      </div>
      <div className="form-field">
        <label htmlFor="team-password">Mot de passe de départ</label>
        <AppInput id="team-password" maxLength={200} autoComplete="off" autoCapitalize="none" spellCheck={false} aria-describedby="team-password-hint" value={form.password} onChange={change('password')} />
        <small id="team-password-hint">Au moins 8 caractères. La personne le changera dans son profil.</small>
        <button type="button" className="text-action" onClick={() => set({ password: randomPassword() })}>En choisir un pour moi</button>
      </div>
      <div className="form-field">
        <label htmlFor="team-phone">Téléphone <span className="optional">(facultatif)</span></label>
        <AppInput id="team-phone" type="tel" maxLength={50} autoComplete="off" value={form.telephone} onChange={change('telephone')} />
      </div>
      <EmailInput id="team-email" label="Son e-mail" optional autoComplete="off" value={form.email} onChange={(email) => set({ email })} hint="Son adresse personnelle. Elle lui servira à retrouver son mot de passe." />
      {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row"><AppButton type="submit" loading={save.isPending}>{submitLabel}</AppButton></div>
    </form>
  );
}
