import React from 'react';
import { Link } from 'react-router-dom';
import '../../../components/catechism/catechism.css';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { useCatechism } from '../../../hooks/queries/useCatechism';
import { useTenant } from '../../../hooks/useTenant';
import { fullName, meetingText, WORRYING } from '../../../utils/catechism';
import { formatJour } from '../../../utils/formatDate';
import { plural } from '../../../utils/programs';

function Members({ parishId, group }) {
  const { data, error, refetch } = useCatechism(parishId, `/appel/${group.id}`);
  return (
    <section>
      <h2>{group.name}</h2>
      <p>{meetingText(group)}. {group.lastRollCall ? `Dernier appel : ${formatJour(group.lastRollCall)}.` : 'Aucun appel pour l’instant.'}</p>
      <div className="button-row"><Link className="btn btn-secondary" to={`/admin/appel?groupe=${group.id}`}>Faire l’appel</Link></div>
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher la liste.</LoadError> : null}
      {data ? (
        <>
          <p className="muted">{plural(data.people.length, 'inscrit')}</p>
          <ul className="rows">{data.people.map((person) => <li key={person.id} className="row-item"><div><p><strong>{fullName(person)}</strong></p>{person.absentInRow ? <small className={person.absentInRow >= WORRYING ? 'due' : undefined}>{person.absentInRow > 1 ? `Absent ${person.absentInRow} fois de suite` : 'Absent la dernière fois'}</small> : null}</div></li>)}</ul>
        </>
      ) : null}
    </section>
  );
}

export default function MyGroupPage() {
  const { activeParish } = useTenant();
  const parishId = activeParish?.id;
  const { data, error, isLoading, refetch } = useCatechism(parishId, '/mes-groupes');
  return (
    <div className="stack roll-call">
      <PageHeader title={data?.length > 1 ? 'Mes groupes' : 'Mon groupe'} subtitle="Pour une fiche à corriger, voyez le secrétariat" />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher vos groupes.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !data.length ? <p role="status">Aucun groupe ne vous est confié pour l’instant. Demandez au secrétariat.</p> : null}
      {data?.map((group) => <Members key={group.id} parishId={parishId} group={group} />)}
    </div>
  );
}
