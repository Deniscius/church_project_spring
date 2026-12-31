import React, { useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import CatechismGroupDialog from '../../../components/catechism/CatechismGroupDialog';
import '../../../components/catechism/catechism.css';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { useCatechism, useCatechismSave } from '../../../hooks/queries/useCatechism';
import { useTenant } from '../../../hooks/useTenant';
import { meetingText, yearName } from '../../../utils/catechism';
import { formatJour } from '../../../utils/formatDate';
import { plural } from '../../../utils/programs';
import { PersonLink } from './CatechismPage';

export default function CatechismGroupPage() {
  const { groupId } = useParams();
  const { state } = useLocation();
  const navigate = useNavigate();
  const { activeParish } = useTenant();
  const parishId = activeParish?.id;
  const [editing, setEditing] = useState(false);
  const { data, error, isLoading, refetch } = useCatechism(parishId, `/groupes/${groupId}`);
  const overview = useCatechism(parishId, `?annee=${data?.year}`, { enabled: Boolean(parishId && data) });
  const teachers = useCatechism(parishId, '/catechistes', { enabled: Boolean(parishId) && editing });
  const save = useCatechismSave(parishId);
  const group = data?.group;
  return (
    <div className="stack">
      <PageHeader title={group?.name || 'Groupe'} subtitle={group ? `${meetingText(group)}, ${yearName(data.year)}` : ' '} backTo={`/admin/catechese${data ? `?annee=${data.year}` : ''}`} backLabel="Catéchèse" actions={group ? <Link className="btn btn-primary" to={`/admin/appel?groupe=${group.id}`}>Faire l’appel</Link> : null} />
      {error ? <LoadError onRetry={refetch}>{error.status === 404 ? error.message : 'Impossible d’afficher ce groupe.'}</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {state?.notice ? <p className="alert-success" role="status">{state.notice}</p> : null}
      {group ? (
        <>
          <p className={group.teachers.length ? undefined : 'due'}>{group.teachers.length ? <>Avec <strong>{group.teachers.map(({ name }) => name).join(', ')}</strong>.</> : <strong>Catéchiste à trouver.</strong>} {group.lastRollCall ? `Dernier appel : ${formatJour(group.lastRollCall)}.` : 'Aucun appel pour l’instant.'}</p>
          <div className="button-row"><Link className="text-action" to={`/admin/catechese/inscrire?groupe=${group.id}&annee=${data.year}`}>Inscrire une personne ici</Link><button type="button" className="text-action" onClick={() => { save.reset(); setEditing(true); }}>Modifier le groupe</button></div>
          <section>
            <h2>{plural(data.people.length, 'inscrit')}</h2>
            {data.people.length ? <ul className="rows">{data.people.map((person) => <PersonLink key={person.id} person={person} />)}</ul> : <p className="muted" role="status">Personne dans ce groupe pour l’instant.</p>}
          </section>
        </>
      ) : null}
      {editing && teachers.data && overview.data ? (
        <CatechismGroupDialog
          group={group}
          year={data.year}
          settings={overview.data.settings}
          places={overview.data.places}
          teachers={teachers.data.filter(({ active }) => active)}
          save={save}
          onClose={() => setEditing(false)}
          onSaved={() => setEditing(false)}
          onRemove={data.people.length || group.lastRollCall ? null : () => save.mutate([`/groupes/${group.id}`, 'DELETE'], { onSuccess: () => navigate('/admin/catechese', { replace: true }) })}
        />
      ) : null}
    </div>
  );
}
