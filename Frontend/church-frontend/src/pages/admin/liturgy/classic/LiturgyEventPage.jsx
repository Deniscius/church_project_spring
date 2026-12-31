import React, { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import AppButton from '../../../../components/ui/AppButton';
import AppDialog from '../../../../components/ui/AppDialog';
import AppInput from '../../../../components/ui/AppInput';
import LoadError from '../../../../components/ui/LoadError';
import PageHeader from '../../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../../constants/roles';
import { useLiturgy, useLiturgySave } from '../../../../hooks/queries/useLiturgy';
import { usePermissions } from '../../../../hooks/usePermissions';
import { useTenant } from '../../../../hooks/useTenant';
import { liturgyRequest } from '../../../../services/liturgy.service';
import { formatJour, majuscule } from '../../../../utils/formatDate';
import { formatHeure } from '../../../../utils/formatTime';
import { sortRoles } from '../../../../utils/liturgy';
import { eventState, unavailable } from './state';
import EventForm from '../EventForm';
import '../liturgy.css';

const FIRST_TEAM = 'Composition de l’équipe';
const keyOf = (links) => links.map((link) => `${link.roleCode}:${link.participantId}`).sort().join('|');

/** Un service, une ou plusieurs personnes. */
function RoleField({ role, chosen, people, blockedBy, onChange }) {
  const [more, setMore] = useState(false);
  const slots = [...chosen, ...(!chosen.length || more ? [''] : [])];
  const set = (index, id) => {
    const next = [...chosen];
    if (id) next[index] = id; else next.splice(index, 1);
    setMore(false);
    onChange(next);
  };
  return (
    <div className="team-role" role="group" aria-label={role.label}>
      <span>{role.label}</span>
      <div>
        {slots.map((value, index) => (
          <select
            key={value || 'vide'}
            className="select"
            aria-label={index ? `${role.label}, personne ${index + 1}` : role.label}
            value={value}
            onChange={(event) => set(index, event.target.value)}
          >
            <option value="">{people.length ? 'Personne' : 'Personne ne peut assurer ce service'}</option>
            {people.filter((person) => person.id === value || !chosen.includes(person.id)).map((person) => {
              const reason = blockedBy(person.id);
              return <option key={person.id} value={person.id} disabled={Boolean(reason) && person.id !== value}>{person.name}{reason ? ` (${reason})` : ''}</option>;
            })}
          </select>
        ))}
        {chosen.length && !more && role.code !== 'CELEBRANT' && people.length > chosen.length ? (
          <button type="button" className="text-action" onClick={() => setMore(true)}>Ajouter quelqu’un</button>
        ) : null}
      </div>
    </div>
  );
}

function TeamForm({ event, data, save, onDone }) {
  const [links, setLinks] = useState(event.assignments);
  const [reason, setReason] = useState('');
  const [problem, setProblem] = useState('');
  const roles = sortRoles(data.roles);
  const changed = keyOf(links) !== keyOf(event.assignments);
  const needsReason = changed && event.assignments.length > 0;

  const submit = (publish) => {
    if (publish && event.kind === 'MASS' && !links.some((link) => link.roleCode === 'CELEBRANT')) {
      setProblem('Choisissez le célébrant principal avant de publier.');
      return;
    }
    if (needsReason && !reason.trim()) { setProblem('Écrivez en quelques mots pourquoi l’équipe change.'); return; }
    setProblem('');
    const calls = [];
    if (changed) calls.push([`/evenements/${event.id}/affectations`, 'PUT', { version: event.version, assignments: links, reason: reason.trim() || FIRST_TEAM }]);
    if (publish) calls.push([`/evenements/${event.id}/statut`, 'PUT', { version: event.version + (changed ? 1 : 0), status: 'PUBLISHED' }]);
    if (calls.length) save.mutate(calls, { onSuccess: () => onDone(publish ? 'Équipe publiée.' : 'Équipe enregistrée, pas encore publiée.') });
    else onDone('Rien à enregistrer : l’équipe n’a pas changé.');
  };

  if (!data.participants.some((person) => person.active)) {
    return (
      <p role="status">
        Ajoutez d’abord les prêtres, lecteurs et chorales dans <Link to="/admin/liturgie?vue=personnes">Personnes</Link>. Vous pourrez ensuite former l’équipe ici.
      </p>
    );
  }
  return (
    <form onSubmit={(submitEvent) => { submitEvent.preventDefault(); submit(true); }}>
      <div className="team">
        {roles.map((role) => (
          <RoleField
            key={role.code}
            role={role}
            chosen={links.filter((link) => link.roleCode === role.code).map((link) => link.participantId)}
            people={data.participants.filter((person) => person.active && person.serviceCodes.includes(role.code))}
            blockedBy={(id) => unavailable(id, event, data)}
            onChange={(ids) => {
              setProblem('');
              setLinks((current) => [
                ...current.filter((link) => link.roleCode !== role.code),
                ...ids.map((participantId) => ({ participantId, roleCode: role.code })),
              ]);
            }}
          />
        ))}
      </div>
      {needsReason ? (
        <div className="form-field team-reason">
          <label htmlFor="team-reason">Pourquoi ce changement ?</label>
          <AppInput id="team-reason" maxLength={250} value={reason} onChange={(inputEvent) => setReason(inputEvent.target.value)} />
        </div>
      ) : null}
      {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row">
        <AppButton type="submit" loading={save.isPending}>Publier l’équipe</AppButton>
        <AppButton variant="secondary" disabled={save.isPending} onClick={() => submit(false)}>Enregistrer sans publier</AppButton>
      </div>
    </form>
  );
}

function TeamList({ links, data }) {
  if (!links.length) return <p className="muted">Aucune équipe pour l’instant.</p>;
  return (
    <dl className="facts">
      {sortRoles(data.roles).map((role) => {
        const names = links.filter((link) => link.roleCode === role.code)
          .map((link) => data.participants.find((person) => person.id === link.participantId)?.name || 'Personne retirée');
        return names.length ? <div key={role.code}><dt>{role.label}</dt><dd>{names.join(', ')}</dd></div> : null;
      })}
    </dl>
  );
}

function History({ parishId, event, data }) {
  const [open, setOpen] = useState(false);
  const history = useQuery({
    queryKey: ['liturgy', parishId, 'historique', event.id, event.version],
    queryFn: () => liturgyRequest(parishId, `/evenements/${event.id}/historique`),
    enabled: open,
  });
  const text = (links) => sortRoles(data.roles).flatMap((role) => links.filter((link) => link.roleCode === role.code)
    .map((link) => `${role.label} : ${data.participants.find((person) => person.id === link.participantId)?.name || 'personne retirée'}`)).join(', ') || 'personne';
  return (
    <details className="more" onToggle={(toggle) => setOpen(toggle.currentTarget.open)}>
      <summary>Changements d’équipe</summary>
      {history.isLoading ? <p className="muted">Chargement…</p> : null}
      {history.error ? <LoadError onRetry={history.refetch}>Impossible d’afficher les changements.</LoadError> : null}
      {history.data && !history.data.length ? <p className="muted">Aucun changement.</p> : null}
      <ul className="rows">
        {(history.data || []).map((entry) => (
          <li key={entry.version} className="row-item">
            <div>
              <p>{majuscule(formatJour(entry.createdAt))}, {formatHeure(entry.createdAt.slice(11, 16))} : {entry.reason}</p>
              <small>Avant : {text(entry.before)}</small>
              <small>Après : {text(entry.after)}</small>
            </div>
          </li>
        ))}
      </ul>
    </details>
  );
}

function EventView({ parishId, event, data, editable }) {
  const navigate = useNavigate();
  const [info, setInfo] = useState('');
  const [cancelling, setCancelling] = useState(false);
  const save = useLiturgySave(parishId);
  const state = eventState(event);
  const removed = event.sourceState === 'REMOVED';
  const draft = editable && event.status === 'DRAFT' && !removed;
  const setStatus = (status, onSuccess) => save.mutate([[`/evenements/${event.id}/statut`, 'PUT', { version: event.version, status }]], { onSuccess });

  return (
    <div className="stack">
      <PageHeader
        title={event.title}
        subtitle={`${majuscule(formatJour(event.startsAt))}, ${formatHeure(event.startsAt.slice(11, 16))}, ${event.place}`}
        backTo={`/admin/liturgie?mois=${event.startsAt.slice(0, 7)}`}
        backLabel="Équipes liturgiques"
      />
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {removed ? <p className="alert-warning">Cette messe n’est plus au programme de la paroisse. L’équipe reste ici pour mémoire.</p> : null}
      {event.sourceState === 'REVIEW' ? <p className="alert-warning">L’horaire a changé. Vérifiez que chacun est encore disponible, puis publiez.</p> : null}
      {!event.sourceHoraireId && event.kind === 'MASS' ? <p className="alert-warning">Cette messe n’est pas reliée aux horaires de la paroisse. Vérifiez son jour et son heure.</p> : null}

      <section>
        <div className="section-head"><h2>Équipe</h2><span className={state.due ? 'due' : 'muted'}>{state.label}</span></div>
        {draft
          ? <TeamForm key={event.version} event={event} data={data} save={save} onDone={setInfo} />
          : <TeamList links={event.assignments} data={data} />}
        {editable && event.status === 'PUBLISHED' ? (
          <>
            {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
            <div className="button-row">
              <AppButton variant="secondary" loading={save.isPending} onClick={() => setStatus('DRAFT', () => setInfo('Vous pouvez modifier l’équipe, puis la publier de nouveau.'))}>Modifier l’équipe</AppButton>
            </div>
          </>
        ) : null}
      </section>

      <div>
        {draft ? (
          <details className="more">
            <summary>{event.sourceHoraireId ? 'Durée et lieu' : 'Jour, heure et lieu'}</summary>
            <EventForm
              key={event.version}
              event={event}
              confirmLabel="Enregistrer ces changements"
              secondary
              parishId={parishId}
              onSaved={(saved) => {
                setInfo('Changements enregistrés.');
                navigate(`/admin/liturgie/${saved.startsAt.slice(0, 10)}/${event.id}`, { replace: true });
              }}
            />
          </details>
        ) : null}
        <History parishId={parishId} event={event} data={data} />
        {editable && event.status !== 'CANCELLED' && !event.sourceHoraireId ? (
          <button type="button" className="text-action danger" onClick={() => setCancelling(true)}>Annuler cet office</button>
        ) : null}
      </div>
      <AppDialog
        open={cancelling}
        title={`Annuler « ${event.title} » ?`}
        confirmLabel="Oui, annuler l’office"
        cancelLabel="Revenir"
        danger
        busy={save.isPending}
        onCancel={() => setCancelling(false)}
        onConfirm={() => setStatus('CANCELLED', () => { setCancelling(false); setInfo('Office annulé.'); })}
      >
        <p>Il reste visible dans le mois, avec son équipe, mais ne peut plus être modifié.</p>
        {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      </AppDialog>
    </div>
  );
}

export default function LiturgyEventPage() {
  const { date, eventId } = useParams();
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const query = useLiturgy(activeParish?.id, date, date);
  const event = query.data?.events.find((item) => item.id === eventId);
  if (event) return <EventView key={event.id} parishId={activeParish.id} event={event} data={query.data} editable={has(PERMISSIONS.SCHEDULE_MANAGE)} />;
  return (
    <div className="stack">
      <PageHeader title="Équipe" backTo="/admin/liturgie" backLabel="Équipes liturgiques" />
      {query.error ? <LoadError onRetry={query.refetch}>Impossible d’afficher cette célébration.</LoadError> : (
        <p className="muted" role="status">{query.isLoading || query.isFetching ? 'Chargement…' : 'Cette célébration n’existe plus à cette date.'}</p>
      )}
    </div>
  );
}
