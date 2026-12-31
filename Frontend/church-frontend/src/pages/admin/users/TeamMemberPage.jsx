import React from 'react';
import { useLocation, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import NewPersonForm from '../../../components/admin/people/NewPersonForm';
import PersonForm from '../../../components/admin/people/PersonForm';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { ROUTES } from '../../../constants/routes';
import { useAuth } from '../../../hooks/useAuth';
import { useTenant } from '../../../hooks/useTenant';
import { userService } from '../../../services/user.service';
import { parishJobs, personName } from '../../../utils/teamRoles';

export default function TeamMemberPage() {
  const { id } = useParams();
  const { state } = useLocation();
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
      {activeParish?.id && !id ? <NewPersonForm jobs={parishJobs(activeParish)} start={state?.person} parishId={activeParish.id} backTo={ROUTES.TEAM} submitLabel="Ajouter à l’équipe" /> : null}
      {activeParish?.id && member ? (
        <PersonForm
          key={id}
          person={{ ...member, isGlobal: false }}
          jobs={parishJobs(activeParish)}
          isSelf={user?.id === id}
          backTo={ROUTES.TEAM}
          removal={{
            label: 'Quitte la paroisse',
            title: `${name} quitte la paroisse ?`,
            text: `Son accès à ${activeParish.name} s’arrête tout de suite. Ce qui a été enregistré est gardé. En cas de nomination ailleurs, la plateforme lui ouvrira sa nouvelle paroisse avec le même identifiant.`,
            confirm: 'Oui, arrêter son accès',
            action: () => userService.revokeParoisseAccess(id, activeParish.id),
            done: `${name} n’a plus accès à la paroisse.`,
          }}
        />
      ) : null}
    </div>
  );
}
