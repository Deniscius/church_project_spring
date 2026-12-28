import React from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import NewPersonForm from '../../../components/admin/people/NewPersonForm';
import PersonForm from '../../../components/admin/people/PersonForm';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES, routePath } from '../../../constants/routes';
import { useAffectations, useParishes } from '../../../hooks/queries/usePlatform';
import { useAuth } from '../../../hooks/useAuth';
import { usePermissions } from '../../../hooks/usePermissions';
import { userService } from '../../../services/user.service';
import { servicePeriod } from '../../../utils/affectations';
import { PARISH_JOBS, PLATFORM_JOBS, personName, titleLabel } from '../../../utils/teamRoles';

function Person({ person, isSelf }) {
  const { has } = usePermissions();
  const inParish = has(PERMISSIONS.PARISH_ACCESS_MANAGE) && !person.isGlobal;
  const { data: career, error, refetch } = useAffectations(person.publicId, inParish);
  const name = personName(person);
  const current = career?.find((step) => !step.au);
  if (inParish && !career && !error) return <p className="muted">Chargement…</p>;
  const nominate = routePath(ROUTES.USER_NOMINATE, { id: person.publicId });
  return (
    <div className="stack">
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher son parcours.</LoadError> : null}
      {career && !current ? (
        <div className="stack">
          <p>{name} n’a pas de paroisse et ne peut pas se connecter.</p>
          <div className="button-row"><Link className="btn btn-primary" to={nominate}>Nommer dans une paroisse</Link></div>
        </div>
      ) : null}
      <PersonForm
        person={person}
        jobs={person.isGlobal ? PLATFORM_JOBS : PARISH_JOBS}
        isSelf={isSelf}
        backTo={ROUTES.USERS}
        readOnly={Boolean(career && !current)}
        removal={{
          label: 'Supprimer ce compte',
          title: `Supprimer le compte de ${name} ?`,
          text: `Cette personne ne pourra plus jamais se connecter avec ce compte. Ce qu’elle a enregistré est gardé.${person.isGlobal ? '' : ' Si elle change de paroisse, nommez-la plutôt dans la nouvelle.'}`,
          confirm: 'Oui, supprimer',
          action: () => userService.delete(person.publicId),
          done: `Le compte de ${name} est supprimé.`,
        }}
      >
        {current ? <div><dt>Paroisse</dt><dd><Link className="linkish" to={`${ROUTES.PARISHES}/${current.paroissePublicId}`}>{current.paroisseNom}</Link></dd></div> : null}
      </PersonForm>
      {career?.length ? (
        <section>
          <div className="section-head">
            <h2>Parcours</h2>
            {current ? <Link className="linkish" to={nominate}>Nommer dans une autre paroisse</Link> : null}
          </div>
          <ul className="rows">
            {career.map((step) => (
              <li key={step.publicId} className="row-item"><div><p>{step.paroisseNom}</p><small>{titleLabel(step.roleParoisse)}, {servicePeriod(step)}</small></div></li>
            ))}
          </ul>
        </section>
      ) : null}
    </div>
  );
}

export default function UserPage() {
  const { id } = useParams();
  const { state: arrival } = useLocation();
  const { user } = useAuth();
  const { data: parishes, error: parishError, refetch: retryParishes } = useParishes(!id);
  const { data: person, error, refetch } = useQuery({ queryKey: ['plateforme', 'personne', id], queryFn: () => userService.getById(id), enabled: Boolean(id), refetchOnWindowFocus: false });
  const from = arrival?.parishId;
  return (
    <div className="stack">
      <PageHeader title={id ? personName(person) || 'Utilisateur' : 'Ajouter une personne'} {...(from ? { backTo: `${ROUTES.PARISHES}/${from}`, backLabel: 'Paroisse' } : {})} />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher cette personne.</LoadError> : null}
      {parishError ? <LoadError onRetry={retryParishes}>Impossible d’afficher les paroisses.</LoadError> : null}
      {(id ? !person && !error : !parishes && !parishError) ? <p className="muted">Chargement…</p> : null}
      {!id && parishes ? <NewPersonForm jobs={[...PARISH_JOBS, ...(from ? [] : PLATFORM_JOBS)]} parishes={parishes.filter((parish) => parish.isActive !== false)} parishId={from} backTo={from ? `${ROUTES.PARISHES}/${from}` : ROUTES.USERS} submitLabel="Ajouter cette personne" /> : null}
      {person ? <Person key={`${id}-${person.role}-${person.isActive}`} person={person} isSelf={user?.id === id} /> : null}
    </div>
  );
}
