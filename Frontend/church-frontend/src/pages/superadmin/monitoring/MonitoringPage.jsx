import React, { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import AppAlert from '../../../components/ui/AppAlert';
import AppButton from '../../../components/ui/AppButton';
import PageHeader from '../../../components/ui/PageHeader';
import ViewTabs from '../../../components/ui/ViewTabs';
import { monitoringService } from '../../../services/monitoring.service';
import IncidentList from './IncidentList';
import MetricChart from './MetricChart';
import { INTERRUPTIONS, SERVICES, STATES, dateTime, duration, taskLabel } from './monitoringText';
import './MonitoringPage.css';

const VIEWS = [
  { value: 'maintenant', label: 'Maintenant' },
  { value: 'activite', label: 'Activité' },
  { value: 'arrets', label: 'Arrêts et tâches' },
];
const PERIODS = [
  { value: 1, label: 'Dernière heure' },
  { value: 24, label: '24 heures' },
  { value: 168, label: '7 jours' },
];

function State({ value, idle }) {
  const state = STATES[value] || STATES.INACTIF;
  return <span className={`badge ${state.badge}`.trim()}>{value === 'INACTIF' && idle ? idle : state.label}</span>;
}

function Verdict({ data }) {
  const broken = data.services.filter((s) => s.state === 'PANNE').map((s) => SERVICES[s.code] || s.code)
    .concat(data.tasks.filter((t) => t.state === 'PANNE').map((t) => taskLabel(t.code)));
  const watch = data.services.filter((s) => s.state === 'ATTENTION').map((s) => SERVICES[s.code] || s.code);
  const incidents = data.openIncidents;
  const variant = broken.length ? 'danger' : watch.length || incidents ? 'warning' : 'success';
  return (
    <div className={`alert alert-${variant} monitoring-verdict`} role="status">
      <strong>
        {broken.length ? `En panne : ${broken.join(', ')}`
          : watch.length ? `À surveiller : ${watch.join(', ')}`
            : incidents ? 'Le service fonctionne, avec des erreurs à examiner'
              : 'Tout fonctionne'}
      </strong>
      <span>
        {incidents ? `${incidents} erreur${incidents > 1 ? 's' : ''} à examiner. ` : 'Aucune erreur à examiner. '}
        Serveur démarré le {dateTime(data.startedAt)}{data.version ? `, version ${data.version.slice(0, 7)}` : ''}.
      </span>
    </div>
  );
}

function Unreachable({ error, onRetry, busy }) {
  return (
    <div className="card stack">
      <AppAlert><div><strong>L’état du service n’a pas pu être lu.</strong><p>{error.message}</p></div></AppAlert>
      <p>Cet espace dépend du serveur : s’il est arrêté, il ne peut pas répondre. Dans ce cas :</p>
      <ol>
        <li>ouvrez le tableau de bord de l’hébergeur du serveur et lisez ses derniers journaux ;</li>
        <li>vérifiez l’état de la base de données chez son hébergeur ;</li>
        <li>après la reprise, revenez ici : l’arrêt et sa durée seront affichés.</li>
      </ol>
      <div><AppButton onClick={onRetry} loading={busy}>Réessayer</AppButton></div>
    </div>
  );
}

function Now({ data }) {
  return (
    <>
      <Verdict data={data} />
      <section aria-labelledby="services-title">
        <h2 id="services-title">État des éléments</h2>
        <ul className="rows">
          {data.services.map((service) => (
            <li key={service.code} className="row-item">
              <div><p><strong>{SERVICES[service.code] || service.code}</strong></p><small>{service.detail}</small></div>
              <State value={service.state} />
            </li>
          ))}
        </ul>
      </section>
      <IncidentList />
    </>
  );
}

function Activity({ data, hours, onHours }) {
  const long = hours > 1;
  const number = (value, unit = '') => (value == null ? 'Aucune mesure' : `${value.toLocaleString('fr-FR')}${unit}`);
  return (
    <>
      <ViewTabs label="Période" options={PERIODS} value={hours} onChange={onHours} />
      <div className="sums">
        <div className="sum"><p>Requêtes</p><strong>{number(data.totals.requests)}</strong></div>
        <div className="sum"><p>Erreurs du serveur</p><strong>{number(data.totals.serverErrors)}</strong></div>
        <div className="sum"><p>Réponse moyenne</p><strong>{number(data.totals.averageMs, ' ms')}</strong></div>
        <div className="sum"><p>Réponse la plus lente</p><strong>{number(data.totals.maxMs, ' ms')}</strong></div>
      </div>
      <div className="metric-grid-layout">
        <MetricChart title="Requêtes" points={data.points} field="requests" kind="bar" long={long} />
        <MetricChart title="Erreurs du serveur" points={data.points} field="serverErrors" kind="bar" tone="danger" long={long} />
        <MetricChart title="Temps de réponse moyen" points={data.points} field="averageMs" unit=" ms" long={long} />
        <MetricChart title="Mémoire utilisée" points={data.points} field="memoryPercent" unit=" %" max={100} long={long} />
      </div>
      <p className="muted">Une mesure par minute, gardée 30 jours. Un vide dans un graphique signifie que le serveur ne mesurait rien.</p>
      <section aria-labelledby="routes-title">
        <h2 id="routes-title">Adresses à examiner</h2>
        <p className="muted">Depuis le démarrage du serveur : celles en erreur d’abord, puis les plus lentes.</p>
        {data.routes.length ? (
          <ul className="rows">
            {data.routes.map((route) => (
              <li key={route.name} className="row-item">
                <div><p><code>{route.name}</code></p><small>{route.requests.toLocaleString('fr-FR')} requête{route.requests > 1 ? 's' : ''}, réponse en {route.averageMs.toLocaleString('fr-FR')} ms</small></div>
                {route.errors ? <span className="due">{route.errors.toLocaleString('fr-FR')} erreur{route.errors > 1 ? 's' : ''}</span> : null}
              </li>
            ))}
          </ul>
        ) : <p>Aucune requête depuis le démarrage.</p>}
      </section>
    </>
  );
}

function Stops({ data, hours, onHours }) {
  return (
    <>
      <section className="stack" aria-labelledby="stops-title">
        <h2 id="stops-title">Arrêts et redémarrages</h2>
        <ViewTabs label="Période" options={PERIODS} value={hours} onChange={onHours} />
        {data.interruptions.length ? (
          <ul className="rows">
            {data.interruptions.map((item) => (
              <li key={`${item.kind}${item.from}`} className="row-item">
                <div><p><strong>{INTERRUPTIONS[item.kind] || item.kind}</strong></p><small>Du {dateTime(item.from)} au {dateTime(item.until)}</small></div>
                <strong>{duration(item.from, item.until)}</strong>
              </li>
            ))}
          </ul>
        ) : <p>Aucun arrêt sur cette période.</p>}
      </section>
      <section aria-labelledby="tasks-title">
        <h2 id="tasks-title">Tâches automatiques</h2>
        <ul className="rows">
          {data.tasks.map((task) => (
            <li key={task.code} className="row-item">
              <div><p><strong>{taskLabel(task.code)}</strong></p><small>{task.lastRun ? `Dernier passage : ${dateTime(task.lastRun)}` : 'Pas encore passée'}{task.nextRun ? `, prochain : ${dateTime(task.nextRun)}` : ''}</small></div>
              <State value={task.state} idle="En attente" />
            </li>
          ))}
        </ul>
      </section>
    </>
  );
}

export default function MonitoringPage() {
  const [view, setView] = useState('maintenant');
  const [hours, setHours] = useState(24);
  const query = useQuery({
    queryKey: ['monitoring', 'overview', hours],
    queryFn: () => monitoringService.overview(hours),
    refetchInterval: 60_000,
    placeholderData: (previous) => previous,
    retry: 1,
  });
  const { data } = query;

  return (
    <div className="stack monitoring">
      <PageHeader
        title="Suivi technique"
        subtitle="Ce qui fonctionne, ce qui a échoué, et quand"
        actions={<AppButton variant="secondary" onClick={() => query.refetch()} loading={query.isFetching}>Actualiser</AppButton>}
      />
      {query.isPending ? <p className="muted">Vérification du service…</p> : null}
      {query.isError ? <Unreachable error={query.error} onRetry={() => query.refetch()} busy={query.isFetching} /> : null}
      {data && !query.isError ? (
        <>
          <ViewTabs label="Suivi affiché" options={VIEWS} value={view} onChange={setView} />
          {view === 'maintenant' ? <Now data={data} /> : null}
          {view === 'activite' ? <Activity data={data} hours={hours} onHours={setHours} /> : null}
          {view === 'arrets' ? <Stops data={data} hours={hours} onHours={setHours} /> : null}
        </>
      ) : null}
    </div>
  );
}
