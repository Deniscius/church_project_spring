import React, { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import GroupChoice from '../../../components/catechism/GroupChoice';
import PersonForm from '../../../components/catechism/PersonForm';
import AppDialog from '../../../components/ui/AppDialog';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { useCatechism, useCatechismSave } from '../../../hooks/queries/useCatechism';
import { useTenant } from '../../../hooks/useTenant';
import { fullName, yearName } from '../../../utils/catechism';

export default function EnrolPage() {
  const { activeParish } = useTenant();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const parishId = activeParish?.id;
  const year = params.get('annee');
  const { data, error, refetch } = useCatechism(parishId, year ? `?annee=${year}` : '');
  const save = useCatechismSave(parishId);
  const [groupId, setGroupId] = useState(params.get('groupe'));
  const [same, setSame] = useState(null);
  const group = data?.groups.find(({ id }) => id === groupId);
  const enrol = (person, sure) => save.mutate(['/personnes', 'POST', { person, groupId, sure }], {
    onSuccess: ({ id, same: known }) => (id
      ? navigate(`/admin/catechese/groupe/${groupId}`, { state: { notice: `${fullName(person)} est inscrit(e).` } })
      : setSame({ person, known })),
  });
  return (
    <div className="stack">
      <PageHeader title="Inscrire une personne" subtitle={data ? `Année ${yearName(data.year)}` : ' '} backTo={groupId && params.get('groupe') ? `/admin/catechese/groupe/${params.get('groupe')}` : '/admin/catechese'} backLabel={params.get('groupe') && group ? group.name : 'Catéchèse'} />
      {error ? <LoadError onRetry={refetch}>Impossible d’ouvrir ce formulaire.</LoadError> : null}
      {data && !data.groups.length ? <p>Ajoutez d’abord un groupe dans <Link to="/admin/catechese">la page Catéchèse</Link>.</p> : null}
      {data?.groups.length ? (
        <PersonForm adult={group?.path === 'ADULT'} submitLabel={({ firstNames }) => (firstNames.trim() ? `Inscrire ${firstNames.trim().split(' ')[0]}` : 'Inscrire')} busy={save.isPending} error={same ? null : save.error} check={() => (group ? '' : 'Choisissez le groupe.')} onSubmit={(person) => enrol(person, false)}>
          <GroupChoice groups={data.groups} value={groupId} onChange={setGroupId} />
        </PersonForm>
      ) : null}
      {same ? (
        <AppDialog open title="Est-ce la même personne ?" confirmLabel="Non, c’est quelqu’un d’autre" cancelLabel="Revenir à la fiche" busy={save.isPending} onCancel={() => setSame(null)} onConfirm={() => enrol(same.person, true)}>
          <p>Ce nom est déjà connu. Si c’est la même personne, ouvrez sa fiche pour la réinscrire ou la changer de groupe.</p>
          <ul className="rows">{same.known.map((person) => <li key={person.id}><Link className="row-link" to={`/admin/catechese/personne/${person.id}`}><span><strong>{fullName(person)}</strong><small>{person.group || 'Sans groupe'}</small></span></Link></li>)}</ul>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
    </div>
  );
}
