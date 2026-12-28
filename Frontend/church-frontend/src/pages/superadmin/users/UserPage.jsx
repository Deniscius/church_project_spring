import React from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import NewPersonForm from '../../../components/admin/people/NewPersonForm';
import PersonForm from '../../../components/admin/people/PersonForm';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { useParishAccesses, useParishes } from '../../../hooks/queries/usePlatform';
import { useAuth } from '../../../hooks/useAuth';
import { usePermissions } from '../../../hooks/usePermissions';
import { userService } from '../../../services/user.service';
import { PARISH_JOBS, PLATFORM_JOBS, personName } from '../../../utils/teamRoles';

function Person({ person, isSelf }) {
  const { has } = usePermissions();
  const { data: accesses = [] } = useParishAccesses(has(PERMISSIONS.PARISH_ACCESS_MANAGE) && !person.isGlobal);
  const name = personName(person);
  return (
    <PersonForm
      person={person}
      jobs={person.isGlobal ? PLATFORM_JOBS : PARISH_JOBS}
      isSelf={isSelf}
      backTo={ROUTES.USERS}
      removeLabel="Retirer cette personne"
      removeTitle={`Retirer ${name} ?`}
      removedText={`${name} ne peut plus se connecter.`}
    >
      {accesses.filter((access) => access.userPublicId === person.publicId).map((access) => (
        <div key={access.publicId}><dt>Paroisse</dt><dd><Link className="linkish" to={`${ROUTES.PARISHES}/${access.paroissePublicId}`}>{access.paroisseNom}</Link>{access.active ? '' : ', accès retiré'}</dd></div>
      ))}
    </PersonForm>
  );
}

export default function UserPage() {
  const { id } = useParams();
  const { state: arrival } = useLocation();
  const { user } = useAuth();
  const { data: parishes, error: parishError, refetch: retryParishes } = useParishes(!id);
  const { data: person, error, refetch } = useQuery({ queryKey: ['fiche', 'personne', id], queryFn: () => userService.getById(id), enabled: Boolean(id), refetchOnWindowFocus: false });
  const from = arrival?.parishId;
  return (
    <div className="stack">
      <PageHeader title={id ? personName(person) || 'Utilisateur' : 'Ajouter une personne'} {...(from ? { backTo: `${ROUTES.PARISHES}/${from}`, backLabel: 'Paroisse' } : {})} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher cette personne.</LoadError> : null}
      {parishError ? <LoadError onRetry={retryParishes}>Impossible d’afficher les paroisses.</LoadError> : null}
      {(id ? !person && !error : !parishes && !parishError) ? <p className="muted">Chargement…</p> : null}
      {!id && parishes ? <NewPersonForm jobs={[...PARISH_JOBS, ...(from ? [] : PLATFORM_JOBS)]} parishes={parishes.filter((parish) => parish.isActive !== false)} parishId={from} backTo={from ? `${ROUTES.PARISHES}/${from}` : ROUTES.USERS} submitLabel="Ajouter cette personne" /> : null}
      {person ? <Person key={id} person={person} isSelf={user?.id === id} /> : null}
    </div>
  );
}
