import React, { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import CheckLine from '../../../components/ui/CheckLine';
import ChoiceList from '../../../components/ui/ChoiceList';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { ROLES } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { useAuth } from '../../../hooks/useAuth';
import { useTenant } from '../../../hooks/useTenant';
import { userService } from '../../../services/user.service';
import { formatRole } from '../../../utils/roleMapper';

/** label : fonction gardée dans la fiche d’accès à la paroisse. */
const JOBS = [
  { value: ROLES.SECRETAIRE, title: 'SECRETAIRE', label: 'Secrétaire', hint: 'Reçoit les demandes, encaisse, compte les quêtes.' },
  { value: ROLES.CURE, title: 'GESTIONNAIRE', label: 'Curé', hint: 'Accepte ou refuse les messes spéciales, contrôle les quêtes.' },
  { value: ROLES.COMPTABLE_LOCAL, title: 'CONSULTATION', label: 'Comptable', hint: 'Consulte la trésorerie, contrôle et clôture les quêtes.' },
  { value: ROLES.ADMIN, title: 'ADMIN', label: 'Administrateur', hint: 'Fait tout, et gère l’équipe, les tarifs et les virements.' },
];
const plain = (text) => text.trim().normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
const usualUsername = (form) => [plain(form.prenom).split('-')[0], plain(form.nom)].filter(Boolean).join('.');

function randomPassword() {
  const letters = 'abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789';
  const picks = crypto.getRandomValues(new Uint32Array(12));
  return [...picks].map((pick, index) => (index && index % 4 === 0 ? '-' : '') + letters[pick % letters.length]).join('');
}

function useTeamSave(parishId, onSuccess) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (action) => action(),
    onSuccess: async (...args) => { await queryClient.invalidateQueries({ queryKey: ['equipe', parishId] }); onSuccess(...args); },
  });
}

function NewMember({ parishId }) {
  const [form, setForm] = useState({ prenom: '', nom: '', telephone: '', username: '', password: '', role: ROLES.SECRETAIRE });
  const [problem, setProblem] = useState('');
  const [created, setCreated] = useState(null);
  const save = useTeamSave(parishId, (user) => setCreated({ ...user, password: form.password }));
  const change = (name) => (event) => { setProblem(''); setForm((current) => ({ ...current, [name]: event.target.value })); };
  const username = form.username.trim() || usualUsername(form);

  const submit = (event) => {
    event.preventDefault();
    const missing = [
      [form.prenom.trim().length < 2, 'Écrivez le prénom.'],
      [form.nom.trim().length < 2, 'Écrivez le nom.'],
      [!/^[A-Za-z0-9._-]{3,100}$/.test(username), 'L’identifiant contient au moins 3 lettres ou chiffres, sans espace ni accent.'],
      [form.password.length < 8, 'Le mot de passe contient au moins 8 caractères.'],
    ].find(([test]) => test);
    setProblem(missing ? missing[1] : '');
    if (missing) return;
    save.mutate(() => userService.create({
      nom: form.nom.trim(),
      prenom: form.prenom.trim(),
      username,
      email: '',
      telephone: form.telephone.trim(),
      password: form.password,
      role: form.role,
      isActive: true,
      isGlobal: false,
      paroisses: [{ paroisseId: parishId, roleParoisse: JOBS.find((job) => job.value === form.role).title }],
    }));
  };

  if (created) {
    return (
      <div className="page-form">
        <p className="alert-success" role="status">{created.prenom || form.prenom} peut maintenant se connecter.</p>
        <p>Donnez-lui ces informations en privé. Le mot de passe ne sera plus affiché.</p>
        <dl className="facts">
          <div><dt>Identifiant</dt><dd>{created.username || username}</dd></div>
          <div><dt>Mot de passe</dt><dd>{created.password}</dd></div>
          {created.email ? <div><dt>E-mail</dt><dd>{created.email}</dd></div> : null}
        </dl>
        <div className="button-row"><Link className="btn btn-primary" to={ROUTES.TEAM}>C’est noté</Link></div>
      </div>
    );
  }
  return (
    <form className="page-form" onSubmit={submit}>
      <div className="field-pair">
        <div className="form-field"><label htmlFor="team-first">Prénom</label><AppInput id="team-first" maxLength={150} autoComplete="off" value={form.prenom} onChange={change('prenom')} /></div>
        <div className="form-field"><label htmlFor="team-last">Nom</label><AppInput id="team-last" maxLength={100} autoComplete="off" value={form.nom} onChange={change('nom')} /></div>
      </div>
      <ChoiceList legend="Son rôle" options={JOBS} value={form.role} onChange={(role) => setForm((current) => ({ ...current, role }))} />
      <div className="form-field">
        <label htmlFor="team-username">Identifiant de connexion</label>
        <AppInput id="team-username" maxLength={100} autoComplete="off" autoCapitalize="none" spellCheck={false} placeholder={usualUsername(form)} aria-describedby="team-username-hint" value={form.username} onChange={change('username')} />
        <small id="team-username-hint">{username ? `Ce sera « ${username} ». Il ne changera plus.` : 'Formé avec le prénom et le nom.'}</small>
      </div>
      <div className="form-field">
        <label htmlFor="team-password">Mot de passe de départ</label>
        <AppInput id="team-password" maxLength={200} autoComplete="off" autoCapitalize="none" spellCheck={false} aria-describedby="team-password-hint" value={form.password} onChange={change('password')} />
        <small id="team-password-hint">Au moins 8 caractères. La personne le changera dans son profil.</small>
        <button type="button" className="text-action" onClick={() => { setProblem(''); setForm((current) => ({ ...current, password: randomPassword() })); }}>En choisir un pour moi</button>
      </div>
      <div className="form-field">
        <label htmlFor="team-phone">Téléphone <span className="optional">(facultatif)</span></label>
        <AppInput id="team-phone" type="tel" maxLength={50} autoComplete="off" value={form.telephone} onChange={change('telephone')} />
      </div>
      {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row"><AppButton type="submit" loading={save.isPending}>Ajouter à l’équipe</AppButton></div>
    </form>
  );
}

function Member({ parishId, member, isSelf }) {
  const navigate = useNavigate();
  const [role, setRole] = useState(member.role);
  const [active, setActive] = useState(member.isActive !== false);
  const [removing, setRemoving] = useState(false);
  const save = useTeamSave(parishId, (_, action) => navigate(ROUTES.TEAM, { state: { info: action.done } }));
  const run = (action, done) => save.mutate(Object.assign(action, { done }));
  const name = [member.prenom, member.nom].filter(Boolean).join(' ') || member.username;
  const jobs = JOBS.some((job) => job.value === member.role) ? JOBS : [{ value: member.role, label: formatRole(member.role) }, ...JOBS];

  return (
    <form
      className="page-form"
      onSubmit={(event) => {
        event.preventDefault();
        // Nom, coordonnées et mot de passe appartiennent à la personne : seuls le rôle et l’accès changent ici.
        run(() => userService.update(member.publicId, {
          nom: member.nom || '', prenom: member.prenom || '', username: member.username || '', email: member.email || '', telephone: member.telephone || '', role, isActive: isSelf || active, isGlobal: false,
        }), `${name} : modification enregistrée.`);
      }}
    >
      <dl className="facts">
        <div><dt>Identifiant</dt><dd>{member.username}</dd></div>
        {member.email ? <div><dt>E-mail</dt><dd>{member.email}</dd></div> : null}
        {member.telephone ? <div><dt>Téléphone</dt><dd>{member.telephone}</dd></div> : null}
      </dl>
      {isSelf ? <p>Votre nom, votre téléphone et votre mot de passe se changent dans <Link className="linkish" to={ROUTES.PROFILE}>votre profil</Link>.</p> : null}
      <ChoiceList legend="Rôle" options={jobs} value={role} onChange={setRole} />
      {isSelf ? null : <CheckLine label="Peut se connecter" checked={active} onChange={setActive} />}
      {save.error && !removing ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      <div className="button-row">
        <AppButton type="submit" loading={save.isPending}>Enregistrer</AppButton>
        {isSelf ? null : <button type="button" className="text-action danger" onClick={() => { save.reset(); setRemoving(true); }}>Retirer de l’équipe</button>}
      </div>
      <AppDialog
        open={removing}
        title={`Retirer ${name} de l’équipe ?`}
        confirmLabel="Oui, retirer"
        cancelLabel="Revenir"
        danger
        busy={save.isPending}
        onCancel={() => setRemoving(false)}
        onConfirm={() => run(() => userService.delete(member.publicId), `${name} ne fait plus partie de l’équipe.`)}
      >
        <p>Cette personne ne pourra plus se connecter. Ce qu’elle a enregistré est gardé.</p>
        {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      </AppDialog>
    </form>
  );
}

export default function TeamMemberPage() {
  const { id } = useParams();
  const { activeParish } = useTenant();
  const { user } = useAuth();
  const { data: member, error, refetch } = useQuery({
    queryKey: ['fiche', 'membre', id],
    queryFn: () => userService.getById(id),
    enabled: Boolean(id),
    refetchOnWindowFocus: false,
  });
  return (
    <div className="stack">
      <PageHeader title={id ? [member?.prenom, member?.nom].filter(Boolean).join(' ') || 'Membre' : 'Ajouter une personne'} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher cette personne.</LoadError> : null}
      {id && !member && !error ? <p className="muted">Chargement…</p> : null}
      {activeParish?.id && !id ? <NewMember parishId={activeParish.id} /> : null}
      {activeParish?.id && member ? <Member key={id} parishId={activeParish.id} member={member} isSelf={user?.id === id} /> : null}
    </div>
  );
}
