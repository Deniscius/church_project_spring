import React, { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { usePaymentsToCheck, usePayouts, useRegistrations, useSubscriptions } from '../../../hooks/queries/usePlatform';
import { usePermissions } from '../../../hooks/usePermissions';
import { monitoringService } from '../../../services/monitoring.service';
import { paymentService } from '../../../services/payment.service';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { formatCurrency } from '../../../utils/formatCurrency';
import { SUBSCRIPTION_VIEWS } from '../../../utils/subscriptions';
import { REGISTRATION_VIEWS } from '../inscriptions/registrationState';

const inView = (views, value) => views.find((view) => view.value === value).match;

/** Une ligne par sujet, seulement s’il y a quelque chose à faire. */
function useTodo() {
  const { has } = usePermissions();
  const canExecutePayouts = has(PERMISSIONS.PAYOUT_MANAGE);
  const canWatch = has(PERMISSIONS.SYSTEM_ADMIN);
  const registrations = useRegistrations();
  const subscriptions = useSubscriptions();
  const payouts = usePayouts();
  const canReadFinance = has(PERMISSIONS.FINANCE_READ);
  const toCheck = usePaymentsToCheck(canReadFinance);
  const incidents = useQuery({ queryKey: ['monitoring', 'incidents', false, ''], queryFn: () => monitoringService.incidents({ resolved: false }), enabled: canWatch, retry: 1 });
  const sources = [registrations, subscriptions, payouts, ...(canReadFinance ? [toCheck] : []), ...(canWatch ? [incidents] : [])];
  const count = (source, match) => (source.data || []).filter(match).length;
  const waiting = (payouts.data || []).filter((payout) => payout.statut === 'EN_ATTENTE');
  const lines = [
    { to: `${ROUTES.PARISH_INSCRIPTIONS}?vue=a-lire`, count: count(registrations, inView(REGISTRATION_VIEWS, 'a-lire')), one: 'inscription à lire', many: 'inscriptions à lire' },
    { to: `${ROUTES.PARISH_INSCRIPTIONS}?vue=a-ouvrir`, count: count(registrations, inView(REGISTRATION_VIEWS, 'a-ouvrir')), one: 'paroisse acceptée, accès à ouvrir', many: 'paroisses acceptées, accès à ouvrir' },
    { to: ROUTES.PAYMENTS_TO_CHECK, count: count(toCheck, () => true), one: 'paiement en ligne à vérifier', many: 'paiements en ligne à vérifier' },
    { to: ROUTES.REVERSEMENTS, count: waiting.length, one: canExecutePayouts ? 'virement à faire' : 'virement en attente du comptable', many: canExecutePayouts ? 'virements à faire' : 'virements en attente du comptable', detail: formatCurrency(waiting.reduce((sum, payout) => sum + (payout.montant || 0), 0)) },
    { to: `${ROUTES.SUBSCRIPTIONS}?vue=RETARD`, count: count(subscriptions, inView(SUBSCRIPTION_VIEWS, 'RETARD')), one: 'abonnement en retard', many: 'abonnements en retard' },
    { to: `${ROUTES.SUBSCRIPTIONS}?vue=BIENTOT`, count: count(subscriptions, inView(SUBSCRIPTION_VIEWS, 'BIENTOT')), one: 'abonnement à renouveler bientôt', many: 'abonnements à renouveler bientôt' },
    { to: ROUTES.MONITORING, count: count(incidents, () => true), one: 'erreur technique à examiner', many: 'erreurs techniques à examiner' },
  ].filter((line) => line.count);
  return {
    lines,
    loading: sources.some((source) => source.isLoading),
    failed: sources.some((source) => source.error),
    retry: () => sources.filter((source) => source.error).forEach((source) => source.refetch()),
  };
}

export default function PlatformHomePage() {
  const navigate = useNavigate();
  const { has } = usePermissions();
  const [search, setSearch] = useState('');
  const todo = useTodo();
  const month = parishTodayIso().slice(0, 7);
  const { data: earnings } = useQuery({ queryKey: ['comptabilite', 'gains', month], queryFn: () => paymentService.platformEarnings(month), enabled: has(PERMISSIONS.FINANCE_READ) });

  return (
    <div className="stack">
      <PageHeader title="À faire" />
      {todo.failed ? <LoadError onRetry={todo.retry}>Une partie de la liste n’a pas pu être lue.</LoadError> : null}
      {todo.loading ? <p className="muted">Chargement…</p> : null}
      {todo.lines.length ? (
        <ul className="rows">
          {todo.lines.map((line) => (
            <li key={line.to}>
              <Link className="row-link" to={line.to}>
                <span className="todo-count">{line.count}</span>
                <span><strong>{line.count > 1 ? line.many : line.one}</strong>{line.detail ? <small>{line.detail}</small> : null}</span>
                <Chevron />
              </Link>
            </li>
          ))}
        </ul>
      ) : null}
      {!todo.loading && !todo.failed && !todo.lines.length ? <p role="status">Rien ne vous attend.</p> : null}
      {earnings ? (
        <section aria-labelledby="earnings-title">
          <div className="section-head"><h2 id="earnings-title">Votre part</h2><Link className="text-action" to={ROUTES.EARNINGS}>Voir mes gains</Link></div>
          <div className="sums">
            <div className="sum"><p>Aujourd’hui</p><strong>{formatCurrency(earnings.aujourdhui.montant)}</strong></div>
            <div className="sum"><p>Ce mois-ci</p><strong>{formatCurrency(earnings.duMois.montant)}</strong></div>
          </div>
        </section>
      ) : null}
      <form className="find" onSubmit={(event) => { event.preventDefault(); navigate(ROUTES.PARISHES, { state: { search: search.trim() } }); }}>
        <label htmlFor="home-search">Retrouver une paroisse</label>
        <div>
          <input id="home-search" type="search" className="input" autoComplete="off" aria-describedby="home-search-hint" value={search} onChange={(event) => setSearch(event.target.value)} />
          <button type="submit" className="btn btn-primary">Chercher</button>
        </div>
        <small id="home-search-hint">Nom, quartier, téléphone ou e-mail</small>
      </form>
    </div>
  );
}
