import React, { useState } from 'react';
import { keepPreviousData, useMutation, useQuery } from '@tanstack/react-query';
import AppButton from '../../../components/ui/AppButton';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import Pager from '../../../components/ui/Pager';
import { useDebouncedValue } from '../../../hooks/useDebouncedValue';
import { administrativeAuditService } from '../../../services/administrativeAudit.service';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { ACTION_LABELS, actionLabel, changedFields, targetLabel } from './auditText';

const SIZE = 25;
const actorName = (event) => (!event.actorName || event.actorName === 'Opération SQL' ? 'Le système' : event.actorName);
const moment = (value) => `${formatJour(value)}, ${formatHeure(String(value).slice(11, 16))}`;

function Event({ event }) {
  const fields = changedFields(event.changes);
  // « source=DATABASE; operation=… » est une trace interne, utile seulement en cas d’enquête.
  const technical = /^\w+=/.test(event.details || '');
  const denied = event.outcome === 'DENIED';
  return (
    <li>
      <details className="log-line">
        <summary>
          <span>
            <strong>{actionLabel(event.action)}</strong>
            <small>{actorName(event)}, {moment(event.occurredAt)}</small>
          </span>
          {denied ? <span className="due">Refusé</span> : null}
        </summary>
        <dl className="facts">
          <div><dt>Concerne</dt><dd>{targetLabel(event.targetType) || 'Non précisé'}</dd></div>
          {event.actorUsername && !['SYSTEM', 'ANONYMOUS'].includes(event.actorUsername) ? <div><dt>Identifiant</dt><dd>{event.actorUsername}</dd></div> : null}
          {event.details && !technical ? <div><dt>Détail</dt><dd>{event.details}</dd></div> : null}
          {fields.map(({ key, before, after }) => (
            <div key={key}><dt>{majuscule(key.replaceAll('_', ' '))}</dt><dd>{before != null ? `${before} → ` : ''}{after}</dd></div>
          ))}
          {event.targetPublicId ? <div><dt>Référence de l’élément</dt><dd>{event.targetPublicId}</dd></div> : null}
          {event.requestId ? <div><dt>Référence de l’opération</dt><dd>{event.requestId}</dd></div> : null}
          {technical ? <div><dt>Trace</dt><dd>{event.details}</dd></div> : null}
        </dl>
      </details>
    </li>
  );
}

export default function AdministrativeAuditPage() {
  const [search, setSearch] = useState('');
  const [filters, setFilters] = useState({ action: '', outcome: '', from: '', until: '' });
  const [page, setPage] = useState(0);
  const query = useDebouncedValue(search.trim());
  const asked = { ...Object.fromEntries(Object.entries(filters).filter(([, value]) => value)), query };
  const { data, isLoading, isPlaceholderData, error, refetch } = useQuery({
    queryKey: ['journal', asked, page],
    queryFn: () => administrativeAuditService.search({ ...asked, page, size: SIZE }),
    placeholderData: keepPreviousData,
  });
  const download = useMutation({
    mutationFn: () => administrativeAuditService.exportCsv({ ...asked, page: 0 }),
    onSuccess: (blob) => {
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = 'missanye-journal.csv';
      link.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    },
  });
  const change = (name) => (event) => { setFilters((current) => ({ ...current, [name]: event.target.value })); setPage(0); };
  const rows = data?.content || [];
  const actions = [...new Set([...Object.keys(ACTION_LABELS), ...rows.map((event) => event.action)])]
    .map((value) => ({ value, label: actionLabel(value) }))
    .sort((a, b) => a.label.localeCompare(b.label, 'fr'));

  return (
    <div className="stack">
      <PageHeader title="Journal" subtitle="Qui a fait quoi, et quand" />
      <div className="form-field">
        <label htmlFor="log-search">Rechercher</label>
        <input id="log-search" type="search" className="input" autoComplete="off" aria-describedby="log-search-hint" value={search} onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
        <small id="log-search-hint">Personne, paroisse ou motif</small>
      </div>
      <details className="more">
        <summary>Filtrer ou télécharger</summary>
        <div className="dialog-form">
          <div className="field-pair">
            <div className="form-field"><label htmlFor="log-action">Action</label><select id="log-action" className="select" value={filters.action} onChange={change('action')}><option value="">Toutes</option>{actions.map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}</select></div>
            <div className="form-field"><label htmlFor="log-outcome">Résultat</label><select id="log-outcome" className="select" value={filters.outcome} onChange={change('outcome')}><option value="">Tous</option><option value="SUCCESS">Actions faites</option><option value="DENIED">Actions refusées</option></select></div>
          </div>
          <div className="field-pair">
            <div className="form-field"><label htmlFor="log-from">Depuis</label><input id="log-from" className="input" type="datetime-local" value={filters.from} onChange={change('from')} /></div>
            <div className="form-field"><label htmlFor="log-until">Jusqu’au</label><input id="log-until" className="input" type="datetime-local" value={filters.until} onChange={change('until')} /></div>
          </div>
          <div className="form-field">
            <div><AppButton variant="secondary" loading={download.isPending} onClick={() => download.mutate()}>Télécharger ces lignes</AppButton></div>
            <small>Fichier pour tableur, 1 000 lignes au plus.</small>
          </div>
          {download.error ? <p className="alert-error" role="alert">{download.error.message}</p> : null}
        </div>
      </details>
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher le journal.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !rows.length ? <p className="muted" role="status">Rien ne correspond.</p> : null}
      <ul className="rows" aria-busy={isPlaceholderData}>{rows.map((event) => <Event key={event.publicId} event={event} />)}</ul>
      <Pager data={{ totalElements: data?.totalElements ?? 0, size: SIZE }} page={page} onChange={setPage} busy={isPlaceholderData} />
    </div>
  );
}
