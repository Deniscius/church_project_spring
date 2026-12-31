import React, { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import CheckLine from '../../../components/ui/CheckLine';
import { useLiturgySave } from '../../../hooks/queries/useLiturgy';
import { choirService } from '../../../services/choir.service';
import { addDays } from '../../../utils/celebrationSlots';
import { absenceLabel, PEOPLE_KINDS, PRIEST_ONLY, sortRoles } from '../../../utils/liturgy';
import { parishTodayIso } from '../../../utils/parishCalendar';

const USUAL_SERVICES = {
  PRIEST: ['CELEBRANT', 'CONCELEBRANT'],
  PERSON: ['FIRST_READING', 'PSALM', 'SECOND_READING'],
  GROUP: ['CHOIR', 'ASSOCIATION', 'FIDEI_CUSTOS', 'SERVERS'],
};

function PersonDialog({ person, roles, choirs, groups, save, onClose }) {
  const [draft, setDraft] = useState(() => (person
    ? { name: person.name, kind: person.kind, choirId: person.choirId, serviceCodes: person.serviceCodes, memberIds: person.memberIds || [] }
    : { name: '', kind: 'PERSON', choirId: null, serviceCodes: USUAL_SERVICES.PERSON, memberIds: [] }));
  const [problem, setProblem] = useState('');
  const possible = roles.filter((role) => draft.kind === 'PRIEST' || !PRIEST_ONLY.includes(role.code));

  const submit = () => {
    if (!draft.name.trim()) { setProblem('Écrivez le nom.'); return; }
    if (!draft.serviceCodes.length) { setProblem('Cochez au moins un service.'); return; }
    if (draft.memberIds.length === 1) { setProblem('Cochez au moins deux groupes réunis, ou aucun.'); return; }
    setProblem('');
    save.mutate([person
      ? [`/intervenants/${person.id}`, 'PUT', { participant: draft, version: person.version }]
      : ['/intervenants', 'POST', draft]]);
  };
  const pickChoir = (publicId) => {
    const choir = choirs.find((item) => item.publicId === publicId);
    setDraft({
      ...draft, choirId: choir?.publicId || null, name: choir?.nom || '', serviceCodes: choir ? ['CHOIR'] : USUAL_SERVICES.GROUP,
    });
  };

  return (
    <AppDialog
      open
      title={person ? person.name : 'Ajouter une personne ou un groupe'}
      confirmLabel={person ? 'Enregistrer' : 'Ajouter'}
      cancelLabel="Revenir"
      size="lg"
      busy={save.isPending}
      onCancel={onClose}
      onConfirm={submit}
    >
      <div className="liturgy-form">
        <div className="view-tabs" role="group" aria-label="C’est">
          {Object.entries(PEOPLE_KINDS).map(([kind, label]) => (
            <button
              key={kind}
              type="button"
              aria-pressed={draft.kind === kind}
              disabled={Boolean(person?.choirId)}
              onClick={() => setDraft({ ...draft, kind, choirId: null, memberIds: [], name: draft.choirId ? '' : draft.name, serviceCodes: USUAL_SERVICES[kind] })}
            >
              {label}
            </button>
          ))}
        </div>
        {draft.kind === 'GROUP' && !person && choirs.length ? (
          <div className="form-field">
            <label htmlFor="person-choir">Chorale de la paroisse <span className="optional">(facultatif)</span></label>
            <select id="person-choir" className="select" value={draft.choirId || ''} onChange={(event) => pickChoir(event.target.value)}>
              <option value="">Un autre groupe</option>
              {choirs.map((choir) => <option key={choir.publicId} value={choir.publicId}>{choir.nom}</option>)}
            </select>
          </div>
        ) : null}
        {draft.choirId ? null : (
          <div className="form-field">
            <label htmlFor="person-name">Nom</label>
            <AppInput id="person-name" maxLength={150} value={draft.name} onChange={(event) => setDraft({ ...draft, name: event.target.value })} />
          </div>
        )}
        <fieldset className="check-list">
          <legend>Peut assurer</legend>
          {possible.map((role) => (
            <label key={role.code} className="check-line">
              <input
                type="checkbox"
                checked={draft.serviceCodes.includes(role.code)}
                onChange={(event) => setDraft({
                  ...draft,
                  serviceCodes: event.target.checked
                    ? [...draft.serviceCodes, role.code]
                    : draft.serviceCodes.filter((code) => code !== role.code),
                })}
              />
              {role.label}
            </label>
          ))}
        </fieldset>
        {draft.kind === 'GROUP' && !draft.choirId && groups.length > 1 ? (
          <details className="more" open={draft.memberIds.length > 0 || undefined}>
            <summary>Ce nom réunit plusieurs groupes</summary>
            <fieldset className="check-list">
              <legend>Groupes réunis</legend>
              {groups.map((group) => (
                <CheckLine
                  key={group.id}
                  label={group.name}
                  checked={draft.memberIds.includes(group.id)}
                  onChange={(on) => setDraft({ ...draft, memberIds: on ? [...draft.memberIds, group.id] : draft.memberIds.filter((id) => id !== group.id) })}
                />
              ))}
            </fieldset>
            <p className="muted">Le jour venu, chacun donne sa propre réponse.</p>
          </details>
        ) : null}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}

export function AbsenceDialog({ person, save, onClose }) {
  const [from, setFrom] = useState(parishTodayIso);
  const [to, setTo] = useState('');
  const [hours, setHours] = useState(null);
  const [problem, setProblem] = useState('');

  const submit = () => {
    const last = to || from;
    const startsAt = `${from}T${hours?.start || '00:00'}`;
    const endsAt = hours ? `${last}T${hours.end}` : `${addDays(last || from, 1)}T00:00`;
    if (!from || (hours && (!hours.start || !hours.end))) { setProblem('Indiquez le début et la fin.'); return; }
    if (endsAt <= startsAt) { setProblem('La fin doit venir après le début.'); return; }
    setProblem('');
    save.mutate([['/indisponibilites', 'POST', { participantId: person.id, startsAt, endsAt }]]);
  };

  return (
    <AppDialog
      open
      title={`Absence de ${person.name}`}
      confirmLabel="Enregistrer"
      cancelLabel="Revenir"
      busy={save.isPending}
      onCancel={onClose}
      onConfirm={submit}
    >
      <div className="liturgy-form">
        <div className="field-pair">
          <div className="form-field">
            <label htmlFor="absence-from">Du</label>
            <AppInput id="absence-from" type="date" value={from} onChange={(event) => setFrom(event.target.value)} />
          </div>
          <div className="form-field">
            <label htmlFor="absence-to">Au <span className="optional">(compris)</span></label>
            <AppInput id="absence-to" type="date" min={from} value={to || from} onChange={(event) => setTo(event.target.value)} />
          </div>
        </div>
        <label className="check-line">
          <input type="checkbox" checked={Boolean(hours)} onChange={(event) => setHours(event.target.checked ? { start: '08:00', end: '12:00' } : null)} />
          Seulement quelques heures
        </label>
        {hours ? (
          <div className="field-pair">
            <div className="form-field">
              <label htmlFor="absence-start">De</label>
              <AppInput id="absence-start" type="time" value={hours.start} onChange={(event) => setHours({ ...hours, start: event.target.value })} />
            </div>
            <div className="form-field">
              <label htmlFor="absence-end">À</label>
              <AppInput id="absence-end" type="time" value={hours.end} onChange={(event) => setHours({ ...hours, end: event.target.value })} />
            </div>
          </div>
        ) : null}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}

export default function PeopleTab({ parishId, data, editable, canReadChoirs }) {
  const [dialog, setDialog] = useState(null);
  const [search, setSearch] = useState('');
  const [withArchived, setWithArchived] = useState(false);
  const close = () => setDialog(null);
  const save = useLiturgySave(parishId, { onSuccess: close });
  const quick = useLiturgySave(parishId);
  const choirs = useQuery({
    queryKey: ['liturgy-available-choirs', parishId],
    queryFn: () => choirService.list(parishId),
    enabled: editable && canReadChoirs,
  });
  const roles = sortRoles(data.roles).filter((role) => role.need !== 'HIDDEN');
  const known = new Set(data.participants.map((person) => person.choirId).filter(Boolean));
  const freeChoirs = (choirs.data || []).filter((choir) => choir.isActive !== false && !known.has(choir.publicId));
  const here = (person) => person.active && !(person.leftOn && person.leftOn < parishTodayIso());
  const archived = data.participants.filter((person) => !here(person)).length;
  const term = search.trim().toLocaleLowerCase('fr');
  const people = data.participants
    .filter((person) => (withArchived || here(person)) && person.name.toLocaleLowerCase('fr').includes(term))
    .sort((a, b) => a.name.localeCompare(b.name, 'fr'));
  const open = (value) => { save.reset(); setDialog(value); };

  return (
    <>
      {data.participants.length > 8 ? (
        <div className="form-field">
          <label htmlFor="people-search">Retrouver une personne</label>
          <AppInput id="people-search" type="search" value={search} onChange={(event) => setSearch(event.target.value)} />
        </div>
      ) : null}
      {quick.error ? <p className="alert-error" role="alert">{quick.error.message}</p> : null}
      {people.length ? (
        <ul className="rows">
          {people.map((person) => (
            <li key={person.id} className="row-item person">
              <div>
                <p>{person.name}</p>
                <small>
                  {person.active
                    ? roles.filter((role) => person.serviceCodes.includes(role.code)).map((role) => role.label).join(', ')
                    : 'Archivé'}
                </small>
                {data.absences.filter((absence) => absence.participantId === person.id).map((absence) => (
                  <small key={absence.id} className="due">
                    Absence {absenceLabel(absence)}{' '}
                    {editable ? (
                      <button type="button" className="text-action" disabled={quick.isPending} onClick={() => quick.mutate([[`/indisponibilites/${absence.id}`, 'DELETE']])}>
                        Retirer
                      </button>
                    ) : null}
                  </small>
                ))}
              </div>
              {editable ? (
                <div className="person-actions">
                  {person.active ? (
                    <>
                      <button type="button" className="text-action" aria-label={`Modifier ${person.name}`} onClick={() => open({ kind: 'person', person })}>Modifier</button>
                      <button type="button" className="text-action" aria-label={`Noter une absence de ${person.name}`} onClick={() => open({ kind: 'absence', person })}>Absence</button>
                    </>
                  ) : null}
                  <button
                    type="button"
                    className="text-action"
                    aria-label={`${person.active ? 'Archiver' : 'Réactiver'} ${person.name}`}
                    disabled={quick.isPending}
                    onClick={() => quick.mutate([[`/intervenants/${person.id}/activation`, 'PUT', { active: !person.active, version: person.version }]])}
                  >
                    {person.active ? 'Archiver' : 'Réactiver'}
                  </button>
                </div>
              ) : null}
            </li>
          ))}
        </ul>
      ) : (
        <p className="muted" role="status">
          {term ? 'Personne ne porte ce nom.' : 'Personne pour l’instant. Ajoutez les prêtres, lecteurs, chorales et servants : ils n’ont pas besoin de compte.'}
        </p>
      )}
      <div className="button-row">
        {editable ? <AppButton onClick={() => open({ kind: 'person' })}>Ajouter une personne ou un groupe</AppButton> : null}
        {archived ? (
          <button type="button" className="text-action" onClick={() => setWithArchived((value) => !value)}>
            {withArchived ? 'Masquer les archivés' : `Voir les archivés (${archived})`}
          </button>
        ) : null}
      </div>
      {dialog?.kind === 'person' ? <PersonDialog person={dialog.person} roles={roles} choirs={freeChoirs} groups={data.participants.filter((item) => item.active && item.kind === 'GROUP' && item.id !== dialog.person?.id && !item.memberIds?.length)} save={save} onClose={close} /> : null}
      {dialog?.kind === 'absence' ? <AbsenceDialog person={dialog.person} save={save} onClose={close} /> : null}
    </>
  );
}
