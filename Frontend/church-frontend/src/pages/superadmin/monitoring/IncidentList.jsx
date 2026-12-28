import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import AppAlert from '../../../components/ui/AppAlert';
import AppButton from '../../../components/ui/AppButton';
import AppLoading from '../../../components/ui/AppLoading';
import { copyText } from '../../../utils/clipboard';
import { monitoringService } from '../../../services/monitoring.service';
import { SOURCES, dateTime, incidentReport } from './monitoringText';

const REFERENCE = /[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}/i;

function Incident({ incident }) {
  const client = useQueryClient();
  const [copied, setCopied] = useState('');
  const resolve = useMutation({
    mutationFn: () => monitoringService.resolve(incident.id),
    onSuccess: () => client.invalidateQueries({ queryKey: ['monitoring'] }),
  });

  async function copy() {
    const done = await copyText(incidentReport(incident));
    setCopied(done ? 'Détails copiés.' : 'Copie impossible : sélectionnez le texte ci-dessus.');
  }

  return (
    <li>
      <details className="incident">
        <summary>
          <span className={`badge ${incident.severity === 'ERREUR' ? 'danger' : 'warning'}`}>
            {incident.severity === 'ERREUR' ? 'Erreur' : 'Avertissement'}
          </span>
          <span className="incident-title">
            <strong>{incident.title}</strong>
            <span className="muted">
              {SOURCES[incident.source] || incident.source} · {incident.occurrences.toLocaleString('fr-FR')} fois · dernière : {dateTime(incident.lastSeen)}
              {incident.reopened && !incident.resolvedAt ? ' · revenue après correction' : ''}
            </span>
          </span>
        </summary>
        <div className="incident-body">
          <dl>
            <div><dt>Où</dt><dd>{incident.location}</dd></div>
            <div><dt>Composant</dt><dd>{incident.component}</dd></div>
            {incident.errorType ? <div><dt>Erreur</dt><dd>{incident.errorType}{incident.message ? ` : ${incident.message}` : ''}</dd></div> : null}
            <div><dt>Première fois</dt><dd>{dateTime(incident.firstSeen)}</dd></div>
            {incident.version ? <div><dt>Version</dt><dd>{incident.version.slice(0, 7)}</dd></div> : null}
            {incident.requestIds?.length ? <div><dt>Dernière référence support</dt><dd>{incident.requestIds[0]}</dd></div> : null}
            {incident.resolvedAt ? <div><dt>Résolu</dt><dd>{dateTime(incident.resolvedAt)} par {incident.resolvedBy}</dd></div> : null}
          </dl>
          {incident.stack ? <pre tabIndex={0} aria-label="Trace technique">{incident.stack}</pre> : null}
          <div className="button-row">
            <AppButton variant="secondary" onClick={copy}>Copier les détails</AppButton>
            {incident.resolvedAt ? null : (
              <AppButton variant="secondary" loading={resolve.isPending} onClick={() => resolve.mutate()}>Marquer comme résolu</AppButton>
            )}
            <span role="status" className="muted">{copied}</span>
          </div>
          {resolve.isError ? <AppAlert>{resolve.error.message}</AppAlert> : null}
        </div>
      </details>
    </li>
  );
}

export default function IncidentList() {
  const [resolved, setResolved] = useState(false);
  const [search, setSearch] = useState('');
  const reference = search.match(REFERENCE)?.[0] || '';
  const query = useQuery({
    queryKey: ['monitoring', 'incidents', resolved, reference],
    queryFn: () => monitoringService.incidents(reference ? { reference } : { resolved }),
    refetchInterval: 60_000,
    retry: 1,
  });
  const incidents = query.data || [];

  return (
    <section className="card stack" aria-labelledby="incidents-title">
      <div>
        <h2 id="incidents-title">Incidents</h2>
        <p className="muted">Les erreurs identiques sont regroupées. Une erreur résolue qui revient est rouverte automatiquement.</p>
      </div>
      <div className="form-grid">
        <label className="field"><span>Afficher</span>
          <select className="select" value={resolved ? 'yes' : 'no'} disabled={Boolean(reference)} onChange={(e) => setResolved(e.target.value === 'yes')}>
            <option value="no">Incidents à traiter</option>
            <option value="yes">Incidents résolus</option>
          </select>
        </label>
        <label className="field"><span>Référence support</span>
          <input className="input" type="search" value={search} autoComplete="off" onChange={(e) => setSearch(e.target.value)} aria-describedby="reference-help" />
          <small id="reference-help" className="muted">
            {search && !reference ? 'Collez la référence complète.' : 'Elle est donnée dans le message d’erreur vu par la personne.'}
          </small>
        </label>
      </div>
      {query.isPending ? <AppLoading message="Chargement des incidents…" /> : null}
      {query.isError ? (
        <AppAlert>{query.error.message} <button type="button" className="btn btn-secondary" onClick={() => query.refetch()}>Réessayer</button></AppAlert>
      ) : null}
      {query.isSuccess && !incidents.length ? (
        <p role="status">
          {reference ? 'Aucun incident récent ne porte cette référence.' : resolved ? 'Aucun incident résolu.' : 'Aucun incident à traiter.'}
        </p>
      ) : null}
      {incidents.length ? <ul className="incident-list">{incidents.map((incident) => <Incident key={incident.id} incident={incident} />)}</ul> : null}
      {incidents.length === 100 ? <p className="muted">Seuls les 100 incidents les plus récents sont affichés.</p> : null}
    </section>
  );
}
