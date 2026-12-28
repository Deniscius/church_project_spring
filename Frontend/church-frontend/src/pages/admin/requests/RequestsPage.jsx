import React, { useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import PageHeader from '../../../components/ui/PageHeader';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import Pager from '../../../components/ui/Pager';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { useParishDemandeStats, useParishListe } from '../../../hooks/queries/useParishDemandes';
import { useDebouncedValue } from '../../../hooks/useDebouncedValue';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { demandeDates, demandeState } from '../../../utils/demandeState';
import { formatDateShort } from '../../../utils/formatDate';
import { formatFideleName } from '../../../utils/personName';

const VIEWS = { 'a-traiter': 'A_TRAITER', 'a-venir': 'A_VENIR', toutes: 'TOUTES', archives: 'ARCHIVEES' };

/** Un seul choix au lieu de deux listes à combiner. */
const FILTERS = [
  { value: '', label: 'Toutes les demandes' },
  { value: 'a-accepter', label: 'À accepter', statut: 'EN_ATTENTE' },
  { value: 'a-payer', label: 'À payer', statut: 'VALIDEE', paiement: 'NON_PAYE' },
  { value: 'paiement-echoue', label: 'Paiement échoué', statut: 'VALIDEE', paiement: 'ECHOUE' },
  { value: 'payees', label: 'Payées', paiement: 'PAYE' },
  { value: 'celebrees', label: 'Messes célébrées', statut: 'TERMINEE' },
  { value: 'refusees', label: 'Refusées', statut: 'REJETEE' },
  { value: 'annulees', label: 'Annulées', statut: 'ANNULEE' },
];

const EMPTY = {
  'a-traiter': 'Rien à traiter : aucune réponse attendue, et les messes proches sont payées.',
  'a-venir': 'Aucune messe à venir.',
  toutes: 'Aucune demande ici.',
  archives: 'Aucune demande archivée.',
};

function RequestRow({ demande }) {
  const state = demandeState(demande);
  return (
    <li>
      <Link className="row-link row-link--wide" to={`${ROUTES.REQUESTS}/${demande.publicId}`}>
        <span>
          <strong>{formatFideleName(demande.prenomFidele, demande.nomFidele)}</strong>
          <small className="clamp">{demande.intention}</small>
        </span>
        <span className="row-side row-when">{demandeDates(demande)}</span>
        <span className={`row-side row-state${state.due ? ' due' : ''}`}>
          {state.label}
          {demande.deletedAt ? (
            <small>{formatDateShort(demande.deletedAt)}{demande.deletedByNom ? `, par ${demande.deletedByNom}` : ''}</small>
          ) : null}
        </span>
        <Chevron />
      </Link>
    </li>
  );
}

export default function RequestsPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const { state: arrival } = useLocation();
  const [params, setParams] = useSearchParams();
  const [page, setPage] = useState(0);
  // Terme saisi sur l’accueil : transmis hors de l’adresse, car ce peut être un code de suivi.
  const [search, setSearch] = useState(arrival?.search || '');
  const term = useDebouncedValue(search.trim());

  const canAudit = has(PERMISSIONS.DEMAND_AUDIT);
  const asked = params.get('vue');
  const chosen = VIEWS[asked] && (asked !== 'archives' || canAudit) ? asked : 'a-traiter';
  // Une recherche porte sur toutes les demandes, quel que soit l’onglet ouvert.
  const vue = term && chosen !== 'archives' ? 'toutes' : chosen;
  const filter = (!term && vue === 'toutes' && FILTERS.find((item) => item.value === params.get('filtre'))) || FILTERS[0];

  const { data: stats } = useParishDemandeStats(activeParish?.id);
  const list = useParishListe(activeParish?.id, {
    vue: VIEWS[vue], statut: filter.statut, paiement: filter.paiement, q: term, page, size: 20,
  });
  const rows = list.data?.content || [];

  const open = (next) => {
    setSearch('');
    setPage(0);
    setParams(next, { replace: true });
  };

  const tabs = [
    { value: 'a-traiter', label: 'À traiter', count: stats?.aTraiter },
    { value: 'a-venir', label: 'À venir' },
    { value: 'toutes', label: 'Toutes' },
    ...(canAudit ? [{ value: 'archives', label: 'Archives' }] : []),
  ];

  return (
    <div className="stack">
      <PageHeader
        title="Demandes"
        actions={has(PERMISSIONS.DEMAND_EDIT) ? (
          <Link className="btn btn-primary" to={ROUTES.REQUEST_CREATE}>Nouvelle demande</Link>
        ) : null}
      />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}

      <div className="form-field">
        <label htmlFor="requests-search">Retrouver une demande</label>
        <input
          id="requests-search"
          type="search"
          className="input"
          autoComplete="off"
          aria-describedby="requests-search-hint"
          value={search}
          onChange={(event) => { setSearch(event.target.value); setPage(0); }}
        />
        <small id="requests-search-hint">Nom, téléphone ou code de suivi</small>
      </div>

      <div className="list-head">
        <ViewTabs label="Demandes affichées" options={tabs} value={vue} onChange={(value) => open({ vue: value })} />
      {vue === 'toutes' && !term ? (
        <div className="list-filter">
          <label htmlFor="requests-filter">Afficher</label>
          <select
            id="requests-filter"
            className="select"
            value={filter.value}
            onChange={(event) => open({ vue: 'toutes', ...(event.target.value ? { filtre: event.target.value } : {}) })}
          >
            {FILTERS.map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}
          </select>
        </div>
      ) : null}
      </div>

      {list.error ? <LoadError onRetry={list.refetch}>Impossible d’afficher les demandes.</LoadError> : null}
      {list.isLoading ? <p className="muted">Chargement…</p> : null}
      {list.isLoading || list.error ? null : rows.length ? (
        <ul className="rows" aria-busy={list.isPlaceholderData}>
          {rows.map((demande) => <RequestRow key={demande.publicId} demande={demande} />)}
        </ul>
      ) : (
        <p className="muted" role="status">
          {term ? `Aucune demande trouvée pour « ${term} ». Vérifiez le nom, le téléphone ou le code.` : EMPTY[vue]}
        </p>
      )}
      <Pager data={list.data} page={page} onChange={setPage} busy={list.isPlaceholderData} />
    </div>
  );
}
