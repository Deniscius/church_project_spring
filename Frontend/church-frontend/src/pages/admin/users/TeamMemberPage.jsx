import React from 'react';
import { useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import NewPersonForm from '../../../components/admin/people/NewPersonForm';
import PersonForm from '../../../components/admin/people/PersonForm';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { ROUTES } from '../../../constants/routes';
import { useAuth } from '../../../hooks/useAuth';
import { useTenant } from '../../../hooks/useTenant';
import { userService } from '../../../services/user.service';
import { PARISH_JOBS, personName } from '../../../utils/teamRoles';

export default function TeamMemberPage() {
  const { id } = useParams();
  const { activeParish } = useTenant();
  const { user } = useAuth();
  const { data: member, error, refetch } = useQuery({
    queryKey: ['fiche', 'membre', id],
    queryFn: () => userService.getById(id),
    enabled: Boolean(id),
    refetchOnWindowFocus: false,
  });
  const name = personName(member);
  return (
    <div className="stack">
      <PageHeader title={id ? name || 'Membre' : 'Ajouter une personne'} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher cette personne.</LoadError> : null}
      {id && !member && !error ? <p className="muted">Chargement…</p> : null}
      {activeParish?.id && !id ? <NewPersonForm parishId={activeParish.id} backTo={ROUTES.TEAM} submitLabel="Ajouter à l’équipe" /> : null}
      {activeParish?.id && member ? (
        <PersonForm
          key={id}
          person={{ ...member, isGlobal: false }}
          jobs={PARISH_JOBS}
          isSelf={user?.id === id}
          backTo={ROUTES.TEAM}
          removeLabel="Retirer de l’équipe"
          removeTitle={`Retirer ${name} de l’équipe ?`}
          removedText={`${name} ne fait plus partie de l’équipe.`}
        />
      ) : null}
    </div>
  );
}
