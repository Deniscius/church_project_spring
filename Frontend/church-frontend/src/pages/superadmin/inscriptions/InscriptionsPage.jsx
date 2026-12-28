import React from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import ViewTabs from '../../../components/ui/ViewTabs';
import { ROUTES } from '../../../constants/routes';
import { useRegistrations } from '../../../hooks/queries/usePlatform';
import { formatJour } from '../../../utils/formatDate';
import { REGISTRATION_VIEWS, registrationState } from './registrationState';

const EMPTY = {
  'a-lire': 'Aucune inscription à lire.',
  'a-ouvrir': 'Toutes les paroisses acceptées ont leur accès.',
  'en-service': 'Aucune paroisse inscrite n’est encore en service.',
  refusees: 'Aucune inscription refusée.',
  toutes: 'Aucune inscription pour l’instant.',
};

export default function InscriptionsPage() {
  const { state: arrival } = useLocation();
  const [params, setParams] = useSearchParams();
  const { data, isLoading, error, refetch } = useRegistrations();
  const count = (view) => (data || []).filter(view.match).length;
  // Sans choix, la page s’ouvre sur ce qui attend, sinon sur toutes les inscriptions.
  const view = REGISTRATION_VIEWS.find((item) => item.value === params.get('vue'))
    || REGISTRATION_VIEWS.slice(0, 2).find(count) || REGISTRATION_VIEWS.at(-1);
  const rows = (data || []).filter(view.match).sort((a, b) => String(b.createdAt).localeCompare(String(a.createdAt)));

  return (
    <div className="stack">
      <PageHeader title="Inscriptions" subtitle="Les paroisses qui demandent à utiliser Missanye" />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      {data ? (
        <ViewTabs label="Inscriptions affichées" options={REGISTRATION_VIEWS.map((item, index) => ({ ...item, count: index < 2 ? count(item) : 0 }))} value={view.value} onChange={(vue) => setParams({ vue }, { replace: true })} />
      ) : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les inscriptions.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !rows.length ? <p className="muted" role="status">{EMPTY[view.value]}</p> : null}
      <ul className="rows">
        {rows.map((row) => {
          const state = registrationState(row);
          return (
            <li key={row.publicId}>
              <Link className="row-link row-link--wide" to={`${ROUTES.PARISH_INSCRIPTIONS}/${row.publicId}`}>
                <span><strong>{row.nomParoisse}</strong><small>{[`${row.adminPrenom} ${row.adminNom}`, row.doyenneNom].filter(Boolean).join(', ')}</small></span>
                <span className="row-side row-when">{formatJour(row.createdAt)}</span>
                <span className={`row-side row-state${state.due ? ' due' : ''}`}>{state.label}</span>
                <Chevron />
              </Link>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
