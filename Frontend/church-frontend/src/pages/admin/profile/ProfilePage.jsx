import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import EmailChange from '../../../components/admin/EmailChange';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { useAuth } from '../../../hooks/useAuth';
import { profileService } from '../../../services/user.service';
import { formatRole } from '../../../utils/roleMapper';

function Identity({ profile }) {
  const { patchCurrentUser } = useAuth();
  const queryClient = useQueryClient();
  const [form, setForm] = useState({ prenom: profile.prenom || '', nom: profile.nom || '', telephone: profile.telephone || '' });
  const [problem, setProblem] = useState('');
  const save = useMutation({
    mutationFn: () => profileService.update({ ...form, email: profile.email || '' }),
    onSuccess: (updated) => {
      queryClient.setQueryData(['profil'], updated);
      patchCurrentUser({ firstName: updated.prenom, lastName: updated.nom });
    },
  });
  const change = (name) => (event) => { save.reset(); setForm({ ...form, [name]: event.target.value }); };
  const submit = (event) => {
    event.preventDefault();
    if (form.prenom.trim().length < 2 || form.nom.trim().length < 2) { setProblem('Écrivez votre prénom et votre nom.'); return; }
    setProblem('');
    save.mutate();
  };
  return (
    <form className="page-form" onSubmit={submit}>
      <div className="field-pair">
        <div className="form-field"><label htmlFor="profile-first">Prénom</label><AppInput id="profile-first" autoComplete="given-name" maxLength={150} value={form.prenom} onChange={change('prenom')} /></div>
        <div className="form-field"><label htmlFor="profile-last">Nom</label><AppInput id="profile-last" autoComplete="family-name" maxLength={100} value={form.nom} onChange={change('nom')} /></div>
      </div>
      <div className="form-field">
        <label htmlFor="profile-phone">Téléphone <span className="optional">(facultatif)</span></label>
        <AppInput id="profile-phone" type="tel" autoComplete="tel" maxLength={50} value={form.telephone} onChange={change('telephone')} />
      </div>
      {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      {save.isSuccess ? <p className="alert-success" role="status">Modifications enregistrées.</p> : null}
      <div className="button-row"><AppButton type="submit" loading={save.isPending}>Enregistrer</AppButton></div>
    </form>
  );
}

function Password() {
  const navigate = useNavigate();
  const { logout } = useAuth();
  const [form, setForm] = useState({ current: '', next: '', again: '' });
  const [visible, setVisible] = useState(false);
  const [problem, setProblem] = useState('');
  const save = useMutation({
    mutationFn: () => profileService.changePassword({ currentPassword: form.current, newPassword: form.next }),
    onSuccess: async () => {
      await logout();
      navigate('/admin/login', { replace: true, state: { resetOk: true } });
    },
  });
  const change = (name) => (event) => { setProblem(''); setForm({ ...form, [name]: event.target.value }); };
  const submit = (event) => {
    event.preventDefault();
    const missing = [
      [!form.current, 'Écrivez votre mot de passe actuel.'],
      [form.next.length < 8, 'Le nouveau mot de passe contient au moins 8 caractères.'],
      [form.next !== form.again, 'Les deux nouveaux mots de passe sont différents.'],
    ].find(([test]) => test);
    setProblem(missing ? missing[1] : '');
    if (!missing) save.mutate();
  };
  const type = visible ? 'text' : 'password';
  return (
    <form className="page-form" onSubmit={submit}>
      <p>Vous devrez ensuite vous reconnecter avec le nouveau.</p>
      <div className="form-field"><label htmlFor="password-current">Mot de passe actuel</label><AppInput id="password-current" type={type} autoComplete="current-password" maxLength={200} value={form.current} onChange={change('current')} /></div>
      <div className="form-field"><label htmlFor="password-next">Nouveau mot de passe</label><AppInput id="password-next" type={type} autoComplete="new-password" maxLength={200} aria-describedby="password-hint" value={form.next} onChange={change('next')} /><small id="password-hint">Au moins 8 caractères</small></div>
      <div className="form-field"><label htmlFor="password-again">Le nouveau, encore une fois</label><AppInput id="password-again" type={type} autoComplete="new-password" maxLength={200} value={form.again} onChange={change('again')} /></div>
      <label className="check-line"><input type="checkbox" checked={visible} onChange={(event) => setVisible(event.target.checked)} />Afficher ce que j’écris</label>
      {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row"><AppButton type="submit" variant="secondary" loading={save.isPending}>Changer le mot de passe</AppButton></div>
    </form>
  );
}

export default function ProfilePage() {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const { data: profile, error, refetch } = useQuery({ queryKey: ['profil'], queryFn: profileService.get, refetchOnWindowFocus: false });
  return (
    <div className="stack">
      <PageHeader title="Mon profil" subtitle={formatRole(profile?.role || user?.role)} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher votre profil.</LoadError> : null}
      {!profile && !error ? <p className="muted">Chargement…</p> : null}
      {profile ? (
        <>
          <Identity key={profile.publicId} profile={profile} />
          <section>
            <h2>Connexion</h2>
            <dl className="facts">
              <div><dt>Identifiant</dt><dd>{profile.username}</dd></div>
              <div>
                <dt>E-mail</dt>
                <dd>
                  <EmailChange
                    id="profile-email"
                    current={profile.email}
                    verified={profile.emailVerified}
                    send={profileService.sendEmailCode}
                    confirm={profileService.confirmEmail}
                    onSaved={(updated) => queryClient.setQueryData(['profil'], updated)}
                    hint="Votre adresse personnelle convient. Elle sert à vous connecter et à retrouver votre mot de passe."
                  />
                </dd>
              </div>
            </dl>
            <details className="more"><summary>Changer le mot de passe</summary><Password /></details>
          </section>
        </>
      ) : null}
    </div>
  );
}
