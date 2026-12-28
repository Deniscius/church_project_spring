import React, { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import AppAlert from '../../../components/ui/AppAlert';
import AppButton from '../../../components/ui/AppButton';
import AppLoading from '../../../components/ui/AppLoading';
import PageHeader from '../../../components/ui/PageHeader';
import { monitoringService } from '../../../services/monitoring.service';
import IncidentList from './IncidentList';
import MetricChart from './MetricChart';
import { INTERRUPTIONS, SERVICES, STATES, dateTime, duration, taskLabel } from './monitoringText';
import './MonitoringPage.css';

const PERIODS = [
  { hours: 1, label: 'Dernière heure' },
  { hours: 24, label: '24 heures' },
  { hours: 168, label: '7 jours' },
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
        {incidents ? `${incidents} incident${incidents > 1 ? 's' : ''} à traiter. ` : 'Aucun incident à traiter. '}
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

export default function MonitoringPage() {
  const [hours, setHours] = useState(24);
  const query = useQuery({
    queryKey: ['monitoring', 'overview', hours],
    queryFn: () => monitoringService.overview(hours),
    refetchInterval: 60_000,
    placeholderData: (previous) => previous,
    retry: 1,
  });
  const { data } = query;
  const long = hours > 1;

  return (
    <div className="stack monitoring">
      <PageHeader
        title="Suivi technique"
        subtitle="Ce qui fonctionne, ce qui a échoué, et quand."
        actions={<AppButton variant="secondary" onClick={() => query.refetch()} loading={query.isFetching}>Actualiser</AppButton>}
      />
      {query.isPending ? <AppLoading message="Vérification du service…" /> : null}
      {query.isError ? <Unreachable error={query.error} onRetry={() => query.refetch()} busy={query.isFetching} /> : null}

      {data && !query.isError ? (
        <>
          <Verdict data={data} />

          <section className="card stack" aria-labelledby="services-title">
            <h2 id="services-title">État des éléments</h2>
            <ul className="service-list">
              {data.services.map((service) => (
                <li key={service.code}>
                  <div><strong>{SERVICES[service.code] || service.code}</strong><State value={service.state} /></div>
                  <p className="muted">{service.detail}</p>
                </li>
              ))}
            </ul>
          </section>

          <IncidentList />

          <section className="card stack" aria-labelledby="metrics-title">
            <div className="monitoring-heading">
              <h2 id="metrics-title">Activité</h2>
              <div className="button-row" role="group" aria-label="Période">
                {PERIODS.map((period) => (
                  <button key={period.hours} type="button" className={`btn ${hours === period.hours ? 'btn-primary' : 'btn-secondary'}`} aria-pressed={hours === period.hours} onClick={() => setHours(period.hours)}>
                    {period.label}
                  </button>
                ))}
              </div>
            </div>
            <dl className="metric-totals">
              <div><dt>Requêtes</dt><dd>{data.totals.requests.toLocaleString('fr-FR')}</dd></div>
              <div><dt>Erreurs du serveur</dt><dd>{data.totals.serverErrors.toLocaleString('fr-FR')}</dd></div>
              <div><dt>Réponse moyenne</dt><dd>{data.totals.averageMs == null ? '—' : `${data.totals.averageMs} ms`}</dd></div>
              <div><dt>Réponse la plus lente</dt><dd>{data.totals.maxMs == null ? '—' : `${data.totals.maxMs.toLocaleString('fr-FR')} ms`}</dd></div>
            </dl>
            <div className="metric-grid-layout">
              <MetricChart title="Requêtes" points={data.points} field="requests" kind="bar" long={long} />
              <MetricChart title="Erreurs du serveur" points={data.points} field="serverErrors" kind="bar" tone="danger" long={long} />
              <MetricChart title="Temps de réponse moyen" points={data.points} field="averageMs" unit=" ms" long={long} />
              <MetricChart title="Mémoire utilisée" points={data.points} field="memoryPercent" unit=" %" max={100} long={long} />
            </div>
            <p className="muted">Une mesure par minute, gardée 30 jours. Un vide dans un graphique signifie que le serveur ne mesurait rien.</p>
          </section>

          <section className="card stack" aria-labelledby="stops-title">
            <h2 id="stops-title">Arrêts et redémarrages</h2>
            {data.interruptions.length ? (
              <table className="app-table">
                <thead><tr><th>Événement</th><th>Début</th><th>Reprise</th><th>Durée</th></tr></thead>
                <tbody>
                  {data.interruptions.map((item) => (
                    <tr key={`${item.kind}${item.from}`}>
                      <td data-label="Événement"><strong>{INTERRUPTIONS[item.kind] || item.kind}</strong></td>
                      <td data-label="Début">{dateTime(item.from)}</td>
                      <td data-label="Reprise">{dateTime(item.until)}</td>
                      <td data-label="Durée">{duration(item.from, item.until)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            ) : <p>Aucun arrêt sur cette période.</p>}
          </section>

          <section className="card stack" aria-labelledby="tasks-title">
            <h2 id="tasks-title">Tâches automatiques</h2>
            <table className="app-table">
              <thead><tr><th>Tâche</th><th>État</th><th>Dernier passage</th><th>Prochain passage</th></tr></thead>
              <tbody>
                {data.tasks.map((task) => (
                  <tr key={task.code}>
                    <td data-label="Tâche"><strong>{taskLabel(task.code)}</strong></td>
                    <td data-label="État"><State value={task.state} idle="Pas encore passée" /></td>
                    <td data-label="Dernier passage">{dateTime(task.lastRun)}</td>
                    <td data-label="Prochain passage">{dateTime(task.nextRun)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </section>

          <section className="card stack" aria-labelledby="routes-title">
            <div>
              <h2 id="routes-title">Adresses à examiner</h2>
              <p className="muted">Depuis le démarrage du serveur : celles en erreur d’abord, puis les plus lentes.</p>
            </div>
            {data.routes.length ? (
              <table className="app-table">
                <thead><tr><th>Adresse</th><th>Requêtes</th><th>Erreurs</th><th>Réponse moyenne</th></tr></thead>
                <tbody>
                  {data.routes.map((route) => (
                    <tr key={route.name}>
                      <td data-label="Adresse"><code>{route.name}</code></td>
                      <td data-label="Requêtes">{route.requests.toLocaleString('fr-FR')}</td>
                      <td data-label="Erreurs">{route.errors.toLocaleString('fr-FR')}</td>
                      <td data-label="Réponse moyenne">{route.averageMs.toLocaleString('fr-FR')} ms</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            ) : <p>Aucune requête depuis le démarrage.</p>}
          </section>
        </>
      ) : null}
    </div>
  );
}
