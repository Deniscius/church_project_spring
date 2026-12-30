import React from 'react';
import { Link, useLocation } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { ROUTES } from '../../../constants/routes';
import { useAuth } from '../../../hooks/useAuth';
import { useTenant } from '../../../hooks/useTenant';
import { userService } from '../../../services/user.service';
import { servicePeriod } from '../../../utils/affectations';
import { internshipOver, internshipText, missingRoles } from '../../../utils/internship';
import { formatRole } from '../../../utils/roleMapper';
import { personName, titleLabel } from '../../../utils/teamRoles';

export default function UsersPage() {
  const { activeParish } = useTenant();
  const { user } = useAuth();
  const { state: arrival } = useLocation();
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['equipe', activeParish?.id],
    queryFn: async () => (await userService.getUsersByParoisse(activeParish.id)) || [],
    enabled: Boolean(activeParish?.id),
  });
  const { data: former } = useQuery({
    queryKey: ['equipe', activeParish?.id, 'anciens'],
    queryFn: async () => (await userService.getFormerMembers(activeParish.id)) || [],
    enabled: Boolean(activeParish?.id),
  });

  const missing = data ? missingRoles(data) : [];
  const stateOf = (member) => {
    if (member.isActive === false) return 'Accès bloqué';
    return internshipOver(member) ? 'Stage terminé' : '';
  };

  return (
    <div className="stack">
      <PageHeader title="Équipe" subtitle="Les personnes qui travaillent avec Missanye dans la paroisse" actions={<Link className="btn btn-primary" to={ROUTES.TEAM_CREATE}>Ajouter une personne</Link>} />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher l’équipe.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !data.length ? <p className="muted" role="status">Personne pour l’instant.</p> : null}
      {missing.length ? <div className="email-notice" role="status">{missing.map((text) => <p key={text}>{text}</p>)}</div> : null}
      <ul className="rows">
        {(data || []).map((member) => (
          <li key={member.publicId}>
            <Link className="row-link row-link--wide" to={`${ROUTES.TEAM}/${member.publicId}/modifier`}>
              <span>
                <strong>{[member.prenom, member.nom].filter(Boolean).join(' ') || member.username}{member.publicId === user?.id ? ' (vous)' : ''}</strong>
                <small>{member.username}</small>
                {member.stageFin ? <small>{internshipText(member)}</small> : null}
              </span>
              <span className="row-side row-when">{formatRole(member.role)}</span>
              <span className={`row-side row-state${stateOf(member) ? ' due' : ''}`}>{stateOf(member)}</span>
              <Chevron />
            </Link>
          </li>
        ))}
      </ul>
      {former?.length ? (
        <details className="more">
          <summary>Ont quitté la paroisse</summary>
          <ul className="rows">
            {former.map((member) => (
              <li key={member.publicId} className="row-item">
                <div><p>{personName(member)}</p><small>{titleLabel(member.roleParoisse)}, {servicePeriod(member)}</small></div>
              </li>
            ))}
          </ul>
        </details>
      ) : null}
    </div>
  );
}
