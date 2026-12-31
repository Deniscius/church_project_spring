import React, { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import AnswerMark from '../../../components/ui/AnswerMark';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import CheckLine from '../../../components/ui/CheckLine';
import ChoiceList from '../../../components/ui/ChoiceList';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { useLiturgy, useLiturgySave } from '../../../hooks/queries/useLiturgy';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { liturgyRequest } from '../../../services/liturgy.service';
import { formatJour, formatPart, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import {
  answerLabel, begun, candidates, eventState, expected, servedLabel, sortRoles, teamLines,
} from '../../../utils/liturgy';
import EventForm from './EventForm';
import './liturgy.css';

const formatDayMonth = (value) => formatPart(value.slice(0, 10), { day: 'numeric', month: 'long' }).replace(/^1 /, '1er ');
const keyOf = (links) => links.map((link) => `${link.roleCode}:${link.participantId}`).sort().join('|');

/** Un service, une ou plusieurs personnes. */
function RoleField({ role, chosen, people, onChange }) {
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
            {people.filter((person) => person.id === value || !chosen.includes(person.id)).map((person) => (
              <option key={person.id} value={person.id} disabled={Boolean(person.reason) && person.id !== value}>{person.name}{person.reason ? ` (${person.reason})` : ''}</option>
            ))}
          </select>
        ))}
        {chosen.length && !more && role.code !== 'CELEBRANT' && people.length > chosen.length ? (
          <button type="button" className="text-action" onClick={() => setMore(true)}>Ajouter quelqu’un</button>
        ) : null}
      </div>
    </div>
  );
}

/** Toute l’équipe d’un coup : pour la former, ou la reprendre entièrement. */
function TeamForm({ event, data, save, onSave, onClose }) {
  const [links, setLinks] = useState(event.assignments);
  const roles = sortRoles(data.roles).filter((role) => role.need !== 'HIDDEN' || links.some((link) => link.roleCode === role.code));
  const usual = (role) => event.kind !== 'MASS' || expected(role, event) || event.assignments.some((link) => link.roleCode === role.code);
  const field = (role) => (
    <RoleField
      key={role.code}
      role={role}
      chosen={links.filter((link) => link.roleCode === role.code).map((link) => link.participantId)}
      people={candidates(role.code, event, data)}
      onChange={(ids) => setLinks((current) => [
        ...current.filter((link) => link.roleCode !== role.code),
        ...ids.map((participantId) => ({ participantId, roleCode: role.code })),
      ])}
    />
  );
  const others = roles.filter((role) => !usual(role));

  if (!data.participants.some((person) => person.active)) {
    return (
      <p role="status">
        Ajoutez d’abord les prêtres, lecteurs et chorales dans <Link className="linkish" to="/admin/liturgie?vue=personnes">Personnes</Link>. Vous pourrez ensuite former l’équipe ici.
      </p>
    );
  }
  return (
    <form onSubmit={(submitEvent) => { submitEvent.preventDefault(); onSave(links); }}>
      <div className="team">{roles.filter(usual).map(field)}</div>
      {others.length ? <details className="more team-others"><summary>Autres services</summary><div className="team">{others.map(field)}</div></details> : null}
      {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      <div className="button-row">
        <AppButton type="submit" loading={save.isPending} disabled={keyOf(links) === keyOf(event.assignments)}>Enregistrer l’équipe</AppButton>
        {onClose ? <button type="button" className="text-action" onClick={onClose}>Revenir</button> : null}
      </div>
    </form>
  );
}

function answeredText(line) {
  const { answeredAt, answeredBy } = line.item || {};
  if (!answeredAt || line.state === 'wait') return answerLabel(line);
  return `${answerLabel(line)}, noté le ${formatDayMonth(answeredAt)}${answeredBy ? ` par ${answeredBy}` : ''}`;
}

/** Une ligne par service : qui, sa réponse, et ce qu’on peut faire. */
function TeamLines({ event, lines, editable, onAnswer, onChange, onPsalm }) {
  const started = begun(event);
  return (
    <ul className="rows">
      {lines.map((line) => {
        const { role, item, person, state } = line;
        const name = person?.name || 'Personne retirée';
        const psalm = role.code === 'PSALM' && !item;
        let actions = null;
        if (editable && state === 'choir') {
          actions = <><button type="button" className="text-action" onClick={() => onPsalm(false)}>Le faire lire</button><button type="button" className="text-action" onClick={() => onChange(line)}>Désigner le psalmiste</button></>;
        } else if (editable) {
          actions = (
            <>
              {psalm ? <button type="button" className="text-action" onClick={() => onPsalm(true)}>Le faire chanter</button> : null}
              {item && !started ? <button type="button" className="text-action" aria-label={`${state === 'wait' ? 'Noter' : 'Corriger'} la réponse de ${name}`} onClick={() => onAnswer(line)}>{state === 'wait' ? 'Noter la réponse' : 'Corriger'}</button> : null}
              <button type="button" className="text-action" aria-label={item ? `Changer ${name}, ${role.label}` : `Désigner : ${role.label}`} onClick={() => onChange(line)}>{item ? 'Changer' : 'Désigner'}</button>
            </>
          );
        }
        return (
          <li key={`${role.code}-${item?.participantId || 'vide'}`} className="row-item team-line">
            <span className="team-line-role">{role.label}</span>
            <div className={line.due ? 'due' : ''}>
              <AnswerMark state={state === 'choir' ? 'wait' : state} />
              <div><p>{item ? name : answerLabel(line)}</p>{item || state === 'choir' ? <small>{state === 'choir' ? 'Le maître de chœur désigne le psalmiste' : answeredText(line)}</small> : null}</div>
            </div>
            {actions ? <div className="team-line-actions">{actions}</div> : null}
          </li>
        );
      })}
    </ul>
  );
}

function AnswerDialog({ line, save, onClose, onSave }) {
  const [answer, setAnswer] = useState(line.state === 'no' ? 'UNAVAILABLE' : 'CONFIRMED');
  return (
    <AppDialog open title={line.person?.name || line.role.label} confirmLabel="Enregistrer" cancelLabel="Revenir" busy={save.isPending} onCancel={onClose} onConfirm={() => onSave(answer)}>
      <ChoiceList
        legend="Sa réponse, donnée de vive voix ou au téléphone"
        value={answer}
        onChange={setAnswer}
        options={[
          { value: 'CONFIRMED', label: 'Sera présent' },
          { value: 'UNAVAILABLE', label: 'Ne pourra pas venir', hint: 'Vous choisirez ensuite un remplaçant.' },
          ...(line.state === 'wait' ? [] : [{ value: 'PENDING', label: 'N’a pas encore répondu' }]),
        ]}
      />
      {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
    </AppDialog>
  );
}

function PersonPicker({ line, event, data, save, onClose, onPick }) {
  const [chosen, setChosen] = useState('');
  const [agreed, setAgreed] = useState(false);
  const [search, setSearch] = useState('');
  const [problem, setProblem] = useState('');
  const taken = event.assignments.filter((link) => link.roleCode === line.role.code).map((link) => link.participantId);
  const people = candidates(line.role.code, event, data).filter((person) => !taken.includes(person.id));
  const term = search.trim().toLocaleLowerCase('fr');
  const shown = people.filter((person) => person.id === chosen || person.name.toLocaleLowerCase('fr').includes(term));
  const isUnion = Boolean(people.find((person) => person.id === chosen)?.memberIds?.length);
  const started = begun(event);
  return (
    <AppDialog
      open
      title={line.item ? `Qui remplace ${line.person?.name || 'cette personne'}\u00a0?` : `${line.role.label} : qui\u00a0?`}
      confirmLabel={line.item ? 'Remplacer' : 'Désigner'}
      cancelLabel="Revenir"
      size="lg"
      busy={save.isPending}
      hideConfirm={!people.length && !line.item}
      onCancel={onClose}
      onConfirm={() => { if (chosen) onPick(chosen === 'AUCUN' ? null : chosen, agreed && !isUnion && !started); else setProblem('Choisissez une personne.'); }}
    >
      <div className="liturgy-form">
        {people.length > 8 ? (
          <div className="form-field">
            <label htmlFor="picker-search">Retrouver un nom</label>
            <AppInput id="picker-search" type="search" value={search} onChange={(inputEvent) => setSearch(inputEvent.target.value)} />
          </div>
        ) : null}
        <fieldset className="choice-list">
          <legend>{line.role.label}</legend>
          {shown.map((person) => (
            <label key={person.id} className={person.reason ? 'choice-off' : ''}>
              <input type="radio" name="remplacant" checked={chosen === person.id} disabled={Boolean(person.reason)} onChange={() => { setProblem(''); setChosen(person.id); }} />
              <span>{person.name}<small>{majuscule(person.reason || servedLabel(person.recentServices))}</small></span>
            </label>
          ))}
          {line.item ? (
            <label>
              <input type="radio" name="remplacant" checked={chosen === 'AUCUN'} onChange={() => { setProblem(''); setChosen('AUCUN'); }} />
              <span>Personne pour l’instant<small>{line.person?.name || 'Cette personne'} ne sera plus dans l’équipe.</small></span>
            </label>
          ) : null}
        </fieldset>
        {people.length ? null : <p>Personne d’autre n’assure ce service. Ajoutez quelqu’un dans <Link className="linkish" to="/admin/liturgie?vue=personnes">Personnes</Link>.</p>}
        {chosen && chosen !== 'AUCUN' && !isUnion && !started ? <CheckLine label="Cette personne a déjà dit oui" checked={agreed} onChange={setAgreed} /> : null}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}

/** Après la messe : tout le monde est coché, on ne décoche que les absents. */
function Attendance({ event, data, save, onSave, onClose }) {
  const planned = event.follow.filter((item) => !item.replaces);
  const keyOfItem = (item) => `${item.roleCode}:${item.participantId}`;
  const [absent, setAbsent] = useState(() => Object.fromEntries(planned.filter((item) => item.served === false)
    .map((item) => [keyOfItem(item), event.follow.find((other) => other.roleCode === item.roleCode && other.replaces === item.participantId)?.participantId || ''])));
  const roles = sortRoles(data.roles);
  const nameOf = (id) => data.participants.find((person) => person.id === id)?.name || 'Personne retirée';
  const submit = (submitEvent) => {
    submitEvent.preventDefault();
    onSave(planned.filter((item) => keyOfItem(item) in absent)
      .map((item) => ({ participantId: item.participantId, roleCode: item.roleCode, replacementId: absent[keyOfItem(item)] || null })));
  };
  return (
    <form onSubmit={submit}>
      <p className="muted">Tout le monde est coché. Décochez seulement les absents.</p>
      <ul className="rows attendance">
        {roles.flatMap((role) => planned.filter((item) => item.roleCode === role.code).map((item) => {
          const key = keyOfItem(item);
          const away = key in absent;
          const people = data.participants.filter((person) => person.active && !person.memberIds?.length && person.serviceCodes.includes(role.code)
            && (person.id === absent[key] || (!planned.some((other) => other.roleCode === role.code && other.participantId === person.id)
              && !Object.entries(absent).some(([other, id]) => other !== key && other.startsWith(`${role.code}:`) && id === person.id))));
          return (
            <li key={key} className="row-item team-line">
              <span className="team-line-role">{role.label}</span>
              <CheckLine
                label={nameOf(item.participantId)}
                checked={!away}
                onChange={(on) => setAbsent((current) => {
                  const next = { ...current };
                  if (on) delete next[key]; else next[key] = '';
                  return next;
                })}
              />
              {away ? (
                <label className="attendance-replacement">
                  <span className="due">Remplacé par</span>
                  <select className="select" value={absent[key]} onChange={(inputEvent) => setAbsent({ ...absent, [key]: inputEvent.target.value })}>
                    <option value="">Personne</option>
                    {people.map((person) => <option key={person.id} value={person.id}>{person.name}</option>)}
                  </select>
                </label>
              ) : null}
            </li>
          );
        }))}
      </ul>
      {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      <div className="button-row">
        <AppButton type="submit" loading={save.isPending}>Enregistrer les présences</AppButton>
        {onClose ? <button type="button" className="text-action" onClick={onClose}>Revenir</button> : null}
      </div>
    </form>
  );
}

function AttendanceSummary({ event, data }) {
  const nameOf = (id) => data.participants.find((person) => person.id === id)?.name || 'Personne retirée';
  return (
    <dl className="facts">
      {sortRoles(data.roles).map((role) => {
        const items = event.follow.filter((item) => item.roleCode === role.code && !item.replaces);
        return items.length ? (
          <div key={role.code}>
            <dt>{role.label}</dt>
            <dd>{items.map((item) => {
              const substitute = event.follow.find((other) => other.roleCode === role.code && other.replaces === item.participantId);
              if (item.served !== false) return <span key={item.participantId} className="attendance-name">{nameOf(item.participantId)}</span>;
              return <span key={item.participantId} className="attendance-name">{substitute ? `${nameOf(substitute.participantId)}, à la place de ${nameOf(item.participantId)}` : `Personne : absence de ${nameOf(item.participantId)}`}</span>;
            })}</dd>
          </div>
        ) : null;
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

/** Quelqu’un ne peut pas venir : proposer tout de suite les personnes libres. */
function Unavailable({ line, event, data, save, onPick }) {
  const free = candidates(line.role.code, event, data).filter((person) => !person.reason && !event.assignments.some((link) => link.participantId === person.id));
  const name = line.person?.name || 'Cette personne';
  return (
    <div className="email-notice">
      <div className="team-notice">
        <p><strong>{name} ne peut pas venir.</strong></p>
        <p>{free.length
          ? `${line.role.label}, libres à cette heure : ${free.slice(0, 3).map((person) => `${person.name} (${servedLabel(person.recentServices)})`).join(', ')}.`
          : `${line.role.label} : personne d’autre n’est libre à cette heure.`}</p>
        {free.length ? <AppButton variant="secondary" disabled={save.isPending} onClick={() => onPick(line, free[0].id)}>Confier à {free[0].name}</AppButton> : null}
      </div>
    </div>
  );
}

function EventView({ parishId, event, data, editable, validates }) {
  const navigate = useNavigate();
  const [info, setInfo] = useState('');
  const [dialog, setDialog] = useState(null);
  const [whole, setWhole] = useState(false);
  const [noting, setNoting] = useState(false);
  const [problem, setProblem] = useState('');
  const save = useLiturgySave(parishId);
  const state = eventState(event, data);
  const removed = event.sourceState === 'REMOVED';
  const alive = event.status !== 'CANCELLED' && !removed;
  const started = begun(event);
  const canChange = editable && alive && !event.attendanceAt;
  const published = event.status === 'PUBLISHED';
  const lines = teamLines(event, data);
  const mass = event.kind === 'MASS';
  const base = `/evenements/${event.id}`;
  const open = (value) => { save.reset(); setProblem(''); setDialog(value); };
  const run = (calls, message) => save.mutate(calls, { onSuccess: () => { setDialog(null); setWhole(false); setNoting(false); setProblem(''); setInfo(message); } });

  /** Changer une équipe validée la rouvre d’abord : le curé validera de nouveau. */
  const assign = (assignments, reason, message, agreed) => {
    const version = event.version + (published ? 1 : 0);
    run([
      ...(published ? [[`${base}/statut`, 'PUT', { version: event.version, status: 'DRAFT' }]] : []),
      [`${base}/affectations`, 'PUT', { version, assignments, reason: reason.slice(0, 250) }],
      ...(agreed ? [[`${base}/reponse`, 'PUT', { version: version + 1, participantId: agreed, answer: 'CONFIRMED' }]] : []),
    ], message);
  };
  const pick = (line, id, agreed) => {
    const name = data.participants.find((person) => person.id === id)?.name;
    const old = line.item ? line.person?.name || 'personne retirée' : '';
    const kept = event.assignments.filter((link) => !(line.item && link.roleCode === line.role.code && link.participantId === line.item.participantId));
    const reason = id ? `${line.role.label} : ${name}${old ? ` remplace ${old}` : ''}` : `${line.role.label} : ${old} se retire`;
    const told = agreed || started ? '' : ' Pensez à prévenir, puis à noter la réponse.';
    assign(id ? [...kept, { participantId: id, roleCode: line.role.code }] : kept, reason, id ? `${name} : ${line.role.label.toLocaleLowerCase('fr')}.${told}` : 'Équipe mise à jour.', agreed ? id : null);
  };
  const validate = () => {
    const gone = lines.find((line) => line.state === 'no');
    if (gone) { setProblem(`Remplacez d’abord ${gone.person?.name || 'la personne indisponible'}.`); return; }
    if (mass && !event.assignments.some((link) => link.roleCode === 'CELEBRANT')) { setProblem('Désignez d’abord le célébrant.'); return; }
    if (lines.some((line) => ['wait', 'none'].includes(line.state))) open({ kind: 'validate' });
    else run([[`${base}/statut`, 'PUT', { version: event.version, status: 'PUBLISHED' }]], 'Équipe validée.');
  };
  const waiting = lines.filter((line) => line.state === 'wait').map((line) => line.person?.name);
  const missing = lines.filter((line) => line.state === 'none').map((line) => line.role.label);

  let body;
  if (event.attendanceAt && !noting) {
    body = (
      <>
        <AttendanceSummary event={event} data={data} />
        {editable && alive ? <div className="button-row"><AppButton variant="secondary" onClick={() => { save.reset(); setInfo(''); setNoting(true); }}>Corriger les présences</AppButton></div> : null}
      </>
    );
  } else if (editable && alive && started && event.assignments.length && !whole) {
    body = <Attendance key={event.version} event={event} data={data} save={save} onSave={(absentees) => run([[`${base}/deroulement`, 'PUT', { version: event.version, absentees }]], 'Présences enregistrées.')} onClose={noting ? () => setNoting(false) : null} />;
  } else if (canChange && (whole || !event.assignments.length)) {
    body = <TeamForm key={event.version} event={event} data={data} save={save} onSave={(links) => assign(links, event.assignments.length ? 'Équipe reprise en entier' : 'Composition de l’équipe', started ? 'Équipe enregistrée. Notez maintenant les présences.' : 'Équipe enregistrée. Notez les réponses au fur et à mesure.')} onClose={event.assignments.length ? () => setWhole(false) : null} />;
  } else if (lines.length) {
    body = (
      <>
        <TeamLines
          event={event}
          lines={lines}
          editable={canChange}
          onAnswer={(line) => open({ kind: 'answer', line })}
          onChange={(line) => open({ kind: 'person', line })}
          onPsalm={(sung) => run([[`${base}/psaume`, 'PUT', { version: event.version, sung }]], sung ? 'Le psaume sera chanté par la chorale.' : 'Le psaume sera lu. Désignez la personne qui le lira.')}
        />
        {canChange ? <button type="button" className="text-action" onClick={() => { save.reset(); setInfo(''); setWhole(true); }}>Modifier toute l’équipe</button> : null}
      </>
    );
  } else body = <p className="muted">Aucune équipe pour l’instant.</p>;

  const settled = event.assignments.length > 0 && alive && !started && !whole;
  return (
    <div className="stack">
      <PageHeader
        title={mass && !event.special ? `Messe de ${formatHeure(event.startsAt.slice(11, 16))}` : event.title}
        subtitle={`${majuscule(formatJour(event.startsAt))}, ${mass && !event.special ? '' : `${formatHeure(event.startsAt.slice(11, 16))}, `}${event.place}`}
        backTo={started || !alive ? `/admin/liturgie?mois=${event.startsAt.slice(0, 7)}` : '/admin/liturgie'}
        backLabel="Équipes liturgiques"
      />
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {removed ? <p className="alert-warning">Cette messe n’est plus au programme de la paroisse. L’équipe reste ici pour mémoire.</p> : null}
      {event.sourceState === 'REVIEW' && !started && !lines.some((line) => line.state === 'no') ? <p className="alert-warning">Quelqu’un de l’équipe n’est plus libre à cette heure, ou ne sert plus dans la paroisse. Vérifiez chaque nom, puis validez l’équipe.</p> : null}
      {!event.sourceHoraireId && mass ? <p className="alert-warning">Cette messe n’est pas reliée aux horaires de la paroisse. Vérifiez son jour et son heure.</p> : null}

      <section>
        <div className="section-head">
          <h2>{started && (event.attendanceAt || event.assignments.length) ? 'Qui a servi ?' : mass ? 'L’équipe de cette messe' : 'L’équipe'}</h2>
          <span className={state.due ? 'due' : 'muted'}>{state.label}</span>
        </div>
        {body}
      </section>
      {canChange && settled ? lines.filter((line) => line.state === 'no').map((line) => (
        <Unavailable key={`${line.role.code}-${line.item.participantId}`} line={line} event={event} data={data} save={save} onPick={pick} />
      )) : null}
      {!dialog && !whole && save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      {settled && !published ? (
        <div>
          {problem ? <p className="alert-error" role="alert">{problem}</p> : null}
          {validates
            ? <AppButton loading={save.isPending && !dialog} onClick={validate}>Valider l’équipe</AppButton>
            : <p className="muted">Le curé ou un vicaire validera cette équipe.</p>}
        </div>
      ) : null}

      <div>
        {canChange && event.status === 'DRAFT' && !started ? (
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
          <button type="button" className="text-action danger" onClick={() => open({ kind: 'cancel' })}>Annuler cet office</button>
        ) : null}
      </div>
      {dialog?.kind === 'answer' ? (
        <AnswerDialog line={dialog.line} save={save} onClose={() => setDialog(null)} onSave={(answer) => run([[`${base}/reponse`, 'PUT', { version: event.version, participantId: dialog.line.item.participantId, answer }]], 'Réponse enregistrée.')} />
      ) : null}
      {dialog?.kind === 'person' ? (
        <PersonPicker line={dialog.line} event={event} data={data} save={save} onClose={() => setDialog(null)} onPick={(id, agreed) => pick(dialog.line, id, agreed)} />
      ) : null}
      <AppDialog
        open={dialog?.kind === 'validate'}
        title="Valider dès maintenant ?"
        confirmLabel="Oui, valider l’équipe"
        cancelLabel="Attendre"
        busy={save.isPending}
        onCancel={() => setDialog(null)}
        onConfirm={() => run([[`${base}/statut`, 'PUT', { version: event.version, status: 'PUBLISHED' }]], 'Équipe validée.')}
      >
        {waiting.length ? <p>Sans réponse : {waiting.join(', ')}.</p> : null}
        {missing.length ? <p>Personne n’est désigné pour : {missing.join(', ')}.</p> : null}
        <p>Vous pourrez toujours changer l’équipe ensuite.</p>
        {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      </AppDialog>
      <AppDialog
        open={dialog?.kind === 'cancel'}
        title={`Annuler « ${event.title} » ?`}
        confirmLabel="Oui, annuler l’office"
        cancelLabel="Revenir"
        danger
        busy={save.isPending}
        onCancel={() => setDialog(null)}
        onConfirm={() => run([[`${base}/statut`, 'PUT', { version: event.version, status: 'CANCELLED' }]], 'Office annulé.')}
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
  if (event) return <EventView key={event.id} parishId={activeParish.id} event={event} data={query.data} editable={has(PERMISSIONS.LITURGY_MANAGE)} validates={has(PERMISSIONS.LITURGY_VALIDATE)} />;
  return (
    <div className="stack">
      <PageHeader title="Équipe" backTo="/admin/liturgie" backLabel="Équipes liturgiques" />
      {query.error ? <LoadError onRetry={query.refetch}>Impossible d’afficher cette célébration.</LoadError> : (
        <p className="muted" role="status">{query.isLoading || query.isFetching ? 'Chargement…' : 'Cette célébration n’existe plus à cette date.'}</p>
      )}
    </div>
  );
}
