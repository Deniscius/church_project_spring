import React, { useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import ChoiceList from '../../../components/ui/ChoiceList';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { useClergy, useClergySave } from '../../../hooks/queries/useClergy';
import { useLiturgySave } from '../../../hooks/queries/useLiturgy';
import { useTenant } from '../../../hooks/useTenant';
import { clergyService } from '../../../services/clergy.service';
import { DUTIES, hasLeft, serviceText } from '../../../utils/clergy';
import { AbsenceDialog } from '../liturgy/PeopleTab';
import '../liturgy/liturgy.css';

const OPTIONS = Object.entries(DUTIES).map(([value, label]) => ({ value, label, hint: value === 'PRETRE' ? 'Résident ou de passage' : undefined }));

function MemberForm({ parishId, member, suggestion, accounts }) {
  const navigate = useNavigate();
  const save = useClergySave(parishId);
  const [problem, setProblem] = useState('');
  const [draft, setDraft] = useState({
    name: member?.name || suggestion?.name || '',
    duty: member?.duty || suggestion?.duty || 'VICAIRE',
    startedOn: member?.startedOn || '',
    endedOn: member?.endedOn || '',
    userId: member?.userId || suggestion?.userId || '',
  });
  const set = (values) => { setProblem(''); setDraft({ ...draft, ...values }); };
  const submit = (event) => {
    event.preventDefault();
    if (!draft.name.trim()) { setProblem('Écrivez le nom.'); return; }
    const body = {
      version: member?.version || 0, name: draft.name.trim(), duty: draft.duty,
      startedOn: draft.startedOn || null, endedOn: draft.endedOn || null, userId: draft.userId || null,
    };
    save.mutate(() => (member ? clergyService.update(parishId, member.id, body) : clergyService.add(parishId, body)), {
      onSuccess: () => navigate('/admin/clerge', { state: { info: member ? 'Fiche enregistrée.' : `${body.name} fait partie du clergé.` } }),
    });
  };
  const needsAccount = ['CURE', 'VICAIRE'].includes(draft.duty) && accounts.length > 0;
  return (
    <form className="page-form" onSubmit={submit}>
      <div className="form-field">
        <label htmlFor="clergy-name">Nom, comme il doit s’afficher</label>
        <AppInput id="clergy-name" maxLength={150} value={draft.name} onChange={(event) => set({ name: event.target.value })} />
        <p className="field-hint">Par exemple : Père Jean Amouzou</p>
      </div>
      <ChoiceList legend="Fonction" options={OPTIONS} value={draft.duty} onChange={(duty) => set({ duty })} />
      <div className="field-pair">
        <div className="form-field">
          <label htmlFor="clergy-from">Arrivé le <span className="optional">(facultatif)</span></label>
          <AppInput id="clergy-from" type="date" value={draft.startedOn} onChange={(event) => set({ startedOn: event.target.value })} />
        </div>
        {member?.endedOn || ['PRETRE', 'SEMINARISTE'].includes(draft.duty) ? (
          <div className="form-field">
            <label htmlFor="clergy-to">Dernier jour <span className="optional">(facultatif)</span></label>
            <AppInput id="clergy-to" type="date" min={draft.startedOn || undefined} value={draft.endedOn} onChange={(event) => set({ endedOn: event.target.value })} />
          </div>
        ) : null}
      </div>
      {needsAccount ? (
        <div className="form-field">
          <label htmlFor="clergy-account">Son compte Missanye <span className="optional">(facultatif)</span></label>
          <select id="clergy-account" className="select" value={draft.userId} onChange={(event) => set({ userId: event.target.value })}>
            <option value="">Pas de compte</option>
            {accounts.map((account) => <option key={account.userId} value={account.userId}>{account.name}</option>)}
          </select>
        </div>
      ) : null}
      {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row"><AppButton type="submit" loading={save.isPending}>{member ? 'Enregistrer' : 'Ajouter'}</AppButton></div>
    </form>
  );
}

function MemberActions({ parishId, member }) {
  const navigate = useNavigate();
  const [dialog, setDialog] = useState('');
  const [info, setInfo] = useState('');
  const save = useClergySave(parishId);
  const absence = useLiturgySave(parishId, { onSuccess: () => { setDialog(''); setInfo('Absence enregistrée. Les messes prévues ces jours-là sont dans « Équipes liturgiques », à régler.'); } });
  return (
    <section className="clergy-actions">
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {hasLeft(member) ? null : <Link className="text-action" to={`/admin/clerge/${member.id}/nomination`}>Noter une nouvelle nomination</Link>}
      {member.participantId && !hasLeft(member) ? <button type="button" className="text-action" onClick={() => { absence.reset(); setDialog('absence'); }}>Noter une absence</button> : null}
      <button type="button" className="text-action danger" onClick={() => { save.reset(); setDialog('remove'); }}>Retirer cette fiche</button>
      {dialog === 'absence' ? <AbsenceDialog person={{ id: member.participantId, name: member.name }} save={absence} onClose={() => setDialog('')} /> : null}
      <AppDialog
        open={dialog === 'remove'}
        title={`Retirer la fiche de ${member.name} ?`}
        confirmLabel="Oui, retirer la fiche"
        cancelLabel="Revenir"
        danger
        busy={save.isPending}
        onCancel={() => setDialog('')}
        onConfirm={() => save.mutate(() => clergyService.remove(parishId, member.id), { onSuccess: () => navigate('/admin/clerge', { state: { info: 'Fiche retirée.' } }) })}
      >
        <p>À faire seulement si elle a été ajoutée par erreur. Pour un départ, notez plutôt une nouvelle nomination : son passage reste alors dans l’historique.</p>
        {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      </AppDialog>
    </section>
  );
}

export default function ClergyMemberPage() {
  const { memberId } = useParams();
  const { activeParish } = useTenant();
  const { state } = useLocation();
  const { data, error, isLoading, refetch } = useClergy(activeParish?.id);
  const member = data?.members.find((item) => item.id === memberId);
  const accounts = [
    ...(member?.userId ? [{ userId: member.userId, name: member.name }] : []),
    ...(data?.suggestions || []).filter((item) => item.userId),
  ];
  return (
    <div className="stack">
      <PageHeader
        title={memberId ? member?.name || 'Clergé' : 'Ajouter une personne'}
        subtitle={member ? [DUTIES[member.duty], serviceText(member).toLocaleLowerCase('fr')].filter(Boolean).join(' ') : undefined}
        backTo="/admin/clerge"
        backLabel="Clergé"
      />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher cette fiche.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && memberId && !member ? <p role="status">Cette fiche n’existe plus.</p> : null}
      {data && (member || !memberId) ? <MemberForm key={member?.version ?? 'nouveau'} parishId={activeParish.id} member={member} suggestion={memberId ? null : state?.suggestion} accounts={accounts} /> : null}
      {member ? <MemberActions parishId={activeParish.id} member={member} /> : null}
    </div>
  );
}
