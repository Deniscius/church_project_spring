import React, { useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import Pager from '../../../components/ui/Pager';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { useDeaneries, useParishes } from '../../../hooks/queries/usePlatform';
import { usePermissions } from '../../../hooks/usePermissions';
import { getDoyenneFilter, setDoyenneFilter } from '../../../utils/sensitiveNav';
import { matches } from '../../../utils/search';
import { tenantStatusLabel } from '../../../utils/statusMapper';

const SIZE = 20;
const DUE = ['EN_ATTENTE_PAIEMENT', 'EN_TOLERANCE', 'SUSPENDUE'];
const VIEWS = [
  { value: 'toutes', label: 'Toutes', states: null },
  { value: 'abonnees', label: 'Abonnées', states: ['ACTIVE'] },
  { value: 'a-ouvrir', label: 'Paiement attendu', states: ['EN_ATTENTE_PAIEMENT'] },
  { value: 'en-retard', label: 'En retard', states: ['EN_TOLERANCE', 'SUSPENDUE'] },
  { value: 'sans-abonnement', label: 'Sans abonnement', states: ['PROSPECT', 'RESILIEE'] },
];

export default function ParishesPage() {
  const { has } = usePermissions();
  const { state: arrival } = useLocation();
  const [params, setParams] = useSearchParams();
  const [search, setSearch] = useState(arrival?.search || '');
  const [page, setPage] = useState(0);
  // Le doyenné choisi reste en place quand on revient d’une fiche.
  const [deanery, setDeanery] = useState(() => {
    if (arrival?.doyenneId) setDoyenneFilter(arrival.doyenneId);
    return arrival?.doyenneId || (arrival?.search ? '' : getDoyenneFilter());
  });
  const { data, isLoading, error, refetch } = useParishes();
  const { data: deaneries = [] } = useDeaneries();
  const view = VIEWS.find((item) => item.value === params.get('vue')) || VIEWS[0];
  const inDeanery = (data || []).filter((parish) => !deanery || parish.doyennePublicId === deanery);
  const inView = (parish, { states }) => !states || states.includes(parish.statutTenant);
  const rows = inDeanery
    .filter((parish) => (search.trim() ? matches(search, parish.nom, parish.doyenneNom, parish.adresse, parish.email, parish.telephone) : inView(parish, view)))
    .sort((a, b) => a.nom.localeCompare(b.nom, 'fr'));

  return (
    <div className="stack">
      <PageHeader title="Paroisses" actions={has(PERMISSIONS.PARISH_MANAGE) ? <Link className="btn btn-primary" to={ROUTES.PARISH_CREATE} state={{ doyenneId: deanery }}>Ajouter une paroisse</Link> : null} />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      <div className="filter-line">
        <div className="form-field">
          <label htmlFor="parish-search">Retrouver une paroisse</label>
          <input id="parish-search" type="search" className="input" autoComplete="off" aria-describedby="parish-search-hint" value={search} onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
          <small id="parish-search-hint">Nom, quartier, téléphone ou e-mail</small>
        </div>
        <div className="form-field">
          <label htmlFor="parish-deanery">Doyenné</label>
          <select id="parish-deanery" className="select" value={deanery} onChange={(event) => { setDoyenneFilter(event.target.value); setDeanery(event.target.value); setPage(0); }}>
            <option value="">Tous</option>
            {deaneries.map((item) => <option key={item.publicId} value={item.publicId}>{item.nom}</option>)}
          </select>
        </div>
      </div>
      <ViewTabs
        label="Paroisses affichées"
        options={VIEWS.map((item) => ({ ...item, count: item.states?.some((state) => DUE.includes(state)) ? inDeanery.filter((parish) => inView(parish, item)).length : 0 }))}
        value={search.trim() ? null : view.value}
        onChange={(value) => { setSearch(''); setPage(0); setParams(value === 'toutes' ? {} : { vue: value }, { replace: true }); }}
      />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les paroisses.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !rows.length ? <p className="muted" role="status">{search.trim() ? `Aucune paroisse trouvée pour « ${search.trim()} ».` : 'Aucune paroisse ici.'}</p> : null}
      <ul className="rows">
        {rows.slice(page * SIZE, (page + 1) * SIZE).map((parish) => (
          <li key={parish.publicId}>
            <Link className="row-link row-link--wide" to={`${ROUTES.PARISHES}/${parish.publicId}`}>
              <span><strong>{parish.nom}</strong><small>{parish.doyenneNom}</small></span>
              <span className={`row-side row-state${DUE.includes(parish.statutTenant) ? ' due' : ''}`}>{tenantStatusLabel(parish.statutTenant)}</span>
              <Chevron />
            </Link>
          </li>
        ))}
      </ul>
      <Pager data={{ totalElements: rows.length, size: SIZE }} page={page} onChange={setPage} />
    </div>
  );
}
