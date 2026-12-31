import React, { useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { useClergy, useClergySave } from '../../../hooks/queries/useClergy';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { clergyService } from '../../../services/clergy.service';
import { addDays } from '../../../utils/celebrationSlots';
import { DUTIES, massesToGive, serviceText } from '../../../utils/clergy';
import { formatDate } from '../../../utils/formatDate';
import '../liturgy/liturgy.css';

function DepartureForm({ parishId, member, closesAccounts }) {
  const navigate = useNavigate();
  const save = useClergySave(parishId);
  const [last, setLast] = useState(member.endedOn || '');
  const [successor, setSuccessor] = useState('');
  const [problem, setProblem] = useState('');
  const name = successor.trim();
  const duty = DUTIES[member.duty].toLocaleLowerCase('fr');

  const submit = (event) => {
    event.preventDefault();
    if (!last) { setProblem('Choisissez son dernier jour dans la paroisse.'); return; }
    setProblem('');
    save.mutate(() => clergyService.depart(parishId, member.id, { version: member.version, endedOn: last, successorName: name || null }), {
      onSuccess: (result) => navigate('/admin/clerge', { state: { info: [
        `${member.name} : dernier jour le ${formatDate(last)}.`,
        result.massesToReassign ? `${massesToGive(result.massesToReassign)}.` : '',
        result.accountRemains ? 'Demandez à l’administrateur de fermer son compte.' : '',
      ].filter(Boolean).join(' ') } }),
    });
  };

  return (
    <form className="page-form clergy-departure" onSubmit={submit}>
      <div className="field-pair">
        <div className="form-field">
          <label htmlFor="departure-last">Dernier jour dans la paroisse</label>
          <AppInput id="departure-last" type="date" min={member.startedOn || undefined} value={last} onChange={(event) => { setProblem(''); setLast(event.target.value); }} />
        </div>
        <div className="form-field">
          <label htmlFor="departure-successor">Remplacé par <span className="optional">(si vous le savez)</span></label>
          <AppInput id="departure-successor" maxLength={150} autoComplete="off" value={successor} onChange={(event) => setSuccessor(event.target.value)} />
        </div>
      </div>
      {last ? (
        <section>
          <h2>Ce qui va se passer</h2>
          <dl className="facts">
            {name ? <div><dt>À partir du {formatDate(addDays(last, 1))}</dt><dd>{name} devient {duty}. Son compte se crée dans « Équipe ».</dd></div> : null}
            {member.userId ? <div><dt>Le {formatDate(last)} au soir</dt><dd>{closesAccounts ? `L’accès de ${member.name} à la paroisse s’arrête` : `Demandez à l’administrateur de fermer le compte de ${member.name}`}</dd></div> : null}
            {member.participantId ? <div><dt>Messes prévues ensuite</dt><dd>Elles seront à confier à un autre prêtre</dd></div> : null}
            <div><dt>Ce qui a été fait</dt><dd>Ses messes et ses décisions restent à son nom dans l’historique</dd></div>
          </dl>
        </section>
      ) : null}
      {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row"><AppButton type="submit" loading={save.isPending}>Enregistrer la nomination</AppButton></div>
    </form>
  );
}

export default function ClergyDeparturePage() {
  const { memberId } = useParams();
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const { data, error, isLoading, refetch } = useClergy(activeParish?.id);
  const member = data?.members.find((item) => item.id === memberId);
  return (
    <div className="stack">
      <PageHeader
        title="Nouvelle nomination"
        subtitle={member ? `${member.name}, ${DUTIES[member.duty].toLocaleLowerCase('fr')} ${serviceText(member).toLocaleLowerCase('fr')}`.trim() : undefined}
        backTo={`/admin/clerge/${memberId}`}
        backLabel={member?.name || 'Clergé'}
      />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher cette fiche.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !member ? <p role="status">Cette fiche n’existe plus.</p> : null}
      {member ? <DepartureForm key={member.version} parishId={activeParish.id} member={member} closesAccounts={has(PERMISSIONS.USER_MANAGE)} /> : null}
    </div>
  );
}
