import React, { useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import Pager from '../../../components/ui/Pager';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES, routePath } from '../../../constants/routes';
import { useParishAccesses, usePlatformUsers } from '../../../hooks/queries/usePlatform';
import { useAuth } from '../../../hooks/useAuth';
import { usePermissions } from '../../../hooks/usePermissions';
import { formatRole } from '../../../utils/roleMapper';
import { matches } from '../../../utils/search';
import { personName } from '../../../utils/teamRoles';

const SIZE = 20;
const VIEWS = [
  { value: 'tous', label: 'Tous', match: () => true },
  { value: 'paroisses', label: 'Paroisses', match: (person) => !person.isGlobal },
  { value: 'plateforme', label: 'Plateforme', match: (person) => person.isGlobal },
  { value: 'sans-paroisse', label: 'Sans paroisse', match: (person) => person.homeless },
  { value: 'bloques', label: 'Accès bloqué', match: (person) => person.blocked && !person.homeless },
  { value: 'sans-contact', label: 'Sans contact', match: (person) => !person.email && !person.telephone },
];

/** Toutes les personnes qui se connectent, avec leur paroisse. */
export default function UsersPage() {
  const { user } = useAuth();
  const { has } = usePermissions();
  const { state: arrival } = useLocation();
  const [search, setSearch] = useState('');
  const [view, setView] = useState('tous');
  const [page, setPage] = useState(0);
  const { data, isLoading, error, refetch } = usePlatformUsers();
  const { data: accesses = [], isSuccess: accessesReady } = useParishAccesses(has(PERMISSIONS.PARISH_ACCESS_MANAGE));
  const people = (data || []).map((person) => {
    const own = accesses.filter((access) => access.userPublicId === person.publicId);
    return {
      ...person,
      place: person.isGlobal ? 'Plateforme' : own.map((access) => access.paroisseNom).join(', '),
      homeless: !person.isGlobal && accessesReady && !own.some((access) => access.active),
      deanery: own.map((access) => access.doyenneNom).join(' '),
      blocked: person.isActive === false || (own.length > 0 && own.every((access) => !access.active)),
    };
  });
  const rows = people.filter((person) => (search.trim()
    ? matches(search, person.prenom, person.nom, person.username, person.email, person.telephone, person.place, person.deanery)
    : VIEWS.find((item) => item.value === view).match(person)));

  return (
    <div className="stack">
      <PageHeader title="Utilisateurs" actions={<Link className="btn btn-primary" to={ROUTES.USER_CREATE}>Ajouter une personne</Link>} />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      <div className="form-field">
        <label htmlFor="people-search">Retrouver une personne</label>
        <input id="people-search" type="search" className="input" autoComplete="off" aria-describedby="people-search-hint" value={search} onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
        <small id="people-search-hint">Nom, paroisse, téléphone ou e-mail</small>
      </div>
      <ViewTabs label="Personnes affichées" options={VIEWS} value={search.trim() ? null : view} onChange={(value) => { setSearch(''); setView(value); setPage(0); }} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les utilisateurs.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !rows.length ? <p className="muted" role="status">{search.trim() ? `Personne ne correspond à « ${search.trim()} ».` : 'Personne ici.'}</p> : null}
      <ul className="rows">
        {rows.slice(page * SIZE, (page + 1) * SIZE).map((person) => (
          <li key={person.publicId}>
            <Link className="row-link row-link--wide" to={routePath(ROUTES.USER_EDIT, { id: person.publicId })}>
              <span><strong>{personName(person)}{person.publicId === user?.id ? ' (vous)' : ''}</strong><small>{person.place || 'Aucune paroisse'}</small></span>
              <span className="row-side row-when">{formatRole(person.role)}</span>
              <span className={`row-side row-state${person.blocked || person.homeless ? ' due' : ''}`}>{person.homeless ? 'Sans paroisse' : person.blocked ? 'Accès bloqué' : ''}</span>
              <Chevron />
            </Link>
          </li>
        ))}
      </ul>
      <Pager data={{ totalElements: rows.length, size: SIZE }} page={page} onChange={setPage} />
    </div>
  );
}
