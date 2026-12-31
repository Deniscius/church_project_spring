import React, { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import '../../../components/catechism/catechism.css';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { useCatechism, useCatechismSave } from '../../../hooks/queries/useCatechism';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { fullName, meetingText, WORRYING } from '../../../utils/catechism';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { plural } from '../../../utils/programs';

function Sheet({ parishId, call }) {
  const [absent, setAbsent] = useState(() => call.people.filter(({ present }) => !present).map(({ id }) => id));
  const save = useCatechismSave(parishId);
  const present = call.people.length - absent.length;
  if (!call.people.length) return <p className="muted" role="status">Personne dans ce groupe pour l’instant. Le secrétariat fait les inscriptions.</p>;
  return (
    <>
      <p>{call.taken ? `Appel déjà fait${call.takenBy ? ` par ${call.takenBy}` : ''}. Vous pouvez le corriger.` : 'Tout le monde est coché. Décochez les absents.'}</p>
      <ul className="roll-list">
        {call.people.map((person) => (
          <li key={person.id}>
            <label>
              <input type="checkbox" checked={!absent.includes(person.id)} onChange={(event) => { save.reset(); setAbsent(event.target.checked ? absent.filter((id) => id !== person.id) : [...absent, person.id]); }} />
              <span>{fullName(person)}{person.absentInRow >= WORRYING ? <small>Absent {person.absentInRow} fois de suite</small> : null}</span>
            </label>
          </li>
        ))}
      </ul>
      {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      {save.isSuccess ? <p className="alert-success" role="status">Appel enregistré : {plural(present, 'présent')}, {plural(absent.length, 'absent')}.</p> : null}
      <div className="roll-save"><AppButton loading={save.isPending} onClick={() => save.mutate([`/appel/${call.groupId}`, 'PUT', { date: call.date, absent }])}>Enregistrer : {plural(present, 'présent')}, {plural(absent.length, 'absent')}</AppButton></div>
    </>
  );
}

function Call({ parishId, group, date, onDate, manager }) {
  const { data, error, isLoading, refetch } = useCatechism(parishId, `/appel/${group}${date ? `?date=${date}` : ''}`, { refetchOnWindowFocus: false });
  return (
    <>
      <PageHeader title="Qui est là ?" subtitle={data ? `${data.group}, ${formatJour(data.date)}` : ' '} backTo={manager ? `/admin/catechese/groupe/${group}` : false} backLabel={data?.group || 'Groupe'} />
      {error ? <LoadError onRetry={refetch}>{error.status === 404 ? error.message : 'Impossible d’afficher la liste.'}</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data ? (
        <>
          <Sheet key={`${data.groupId}${data.date}`} parishId={parishId} call={data} />
          <details className="more">
            <summary>Un autre jour</summary>
            <div className="form-field"><label htmlFor="call-date">Date de la rencontre</label><AppInput id="call-date" type="date" max={parishTodayIso()} value={data.date} onChange={(event) => event.target.value && onDate(event.target.value)} /></div>
            {data.dates.length ? <ul className="rows">{data.dates.slice(0, 10).map((day) => <li key={day}><button type="button" className="row-link" onClick={() => onDate(day)}><span><strong>{majuscule(formatJour(day))}</strong></span><Chevron /></button></li>)}</ul> : null}
          </details>
        </>
      ) : null}
    </>
  );
}

/** Le catéchiste arrive droit sur son groupe ; s’il en a plusieurs, il choisit d’abord. */
export default function RollCallPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const [params, setParams] = useSearchParams();
  const parishId = activeParish?.id;
  const { data: groups, error, isLoading, refetch } = useCatechism(parishId, '/mes-groupes');
  const chosen = params.get('groupe') || (groups?.length === 1 ? groups[0].id : null);
  const manager = has(PERMISSIONS.CATECHISM_MANAGE);
  if (chosen) {
    return (
      <div className="stack roll-call">
        <Call parishId={parishId} group={chosen} date={params.get('date')} manager={manager} onDate={(date) => setParams({ groupe: chosen, date }, { replace: true })} />
        {!manager && groups?.length > 1 ? <p><Link className="text-action" to="/admin/appel">Changer de groupe</Link></p> : null}
      </div>
    );
  }
  return (
    <div className="stack roll-call">
      <PageHeader title="Faire l’appel" subtitle="Choisissez votre groupe" />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher vos groupes.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {groups && !groups.length ? <p role="status">Aucun groupe ne vous est confié pour l’instant. Demandez au secrétariat de vous indiquer comme catéchiste d’un groupe.</p> : null}
      {groups?.length ? <ul className="rows">{groups.map((group) => <li key={group.id}><Link className="row-link" to={`/admin/appel?groupe=${group.id}`}><span><strong>{group.name}</strong><small>{meetingText(group)}, {plural(group.people, 'inscrit')}</small></span><Chevron /></Link></li>)}</ul> : null}
    </div>
  );
}
