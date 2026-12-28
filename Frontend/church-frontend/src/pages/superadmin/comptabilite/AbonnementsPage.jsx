import React from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import ViewTabs from '../../../components/ui/ViewTabs';
import { ROUTES } from '../../../constants/routes';
import { useSubscriptionOffers, useSubscriptions } from '../../../hooks/queries/usePlatform';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatDate } from '../../../utils/formatDate';
import { SUBSCRIPTION_VIEWS, planName, subscriptionState } from '../../../utils/subscriptions';

const EMPTY = {
  RETARD: 'Aucun abonnement en retard.',
  BIENTOT: 'Aucun abonnement ne finit bientôt.',
  ATTENTE: 'Aucun paiement attendu.',
  AJOUR: 'Aucun abonnement à jour.',
  TOUS: 'Un abonnement apparaît ici dès qu’une paroisse est acceptée.',
};
const byUrgency = (a, b) => (a.joursRestants ?? Infinity) - (b.joursRestants ?? Infinity) || a.paroisseNom.localeCompare(b.paroisseNom, 'fr');

export default function AbonnementsPage() {
  const [params, setParams] = useSearchParams();
  const { data, isLoading, error, refetch } = useSubscriptions();
  const { data: offers } = useSubscriptionOffers();
  const count = (view) => (data || []).filter(view.match).length;
  const view = SUBSCRIPTION_VIEWS.find((item) => item.value === params.get('vue'))
    || SUBSCRIPTION_VIEWS.slice(0, 3).find(count) || SUBSCRIPTION_VIEWS.at(-1);
  const rows = (data || []).filter(view.match).sort(byUrgency);
  const running = (data || []).filter((row) => row.statut === 'ACTIF');

  return (
    <div className="stack">
      <PageHeader title="Abonnements" subtitle="Ouvrez une paroisse pour demander un paiement ou renouveler." />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les abonnements.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data ? (
        <>
          <ViewTabs label="Abonnements affichés" options={SUBSCRIPTION_VIEWS.map((item, index) => ({ ...item, count: index < 3 ? count(item) : 0 }))} value={view.value} onChange={(vue) => setParams({ vue }, { replace: true })} />
          {rows.length ? (
            <ul className="rows">
              {rows.map((row) => {
                const state = subscriptionState(row);
                return (
                  <li key={row.publicId}>
                    <Link className="row-link row-link--wide" to={`${ROUTES.PARISHES}/${row.paroissePublicId}`}>
                      <span><strong>{row.paroisseNom}</strong><small>{planName(row.plan, offers)}, {formatCurrency(row.montant)}</small></span>
                      <span className="row-side row-when">{row.finAt ? formatDate(row.finAt) : ''}</span>
                      <span className={`row-side row-state${state.due ? ' due' : ''}`}>{state.label}{!row.paroisseActive && row.statut !== 'EN_ATTENTE' ? <small>Accès fermé</small> : null}</span>
                      <Chevron />
                    </Link>
                  </li>
                );
              })}
            </ul>
          ) : <p className="muted" role="status">{EMPTY[view.value]}</p>}
          {running.length ? <p className="muted">{running.length} abonnement{running.length > 1 ? 's' : ''} en cours, pour {formatCurrency(running.reduce((sum, row) => sum + (row.montant || 0), 0))} en tout.</p> : null}
        </>
      ) : null}
    </div>
  );
}
