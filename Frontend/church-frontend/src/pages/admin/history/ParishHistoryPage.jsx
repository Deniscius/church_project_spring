import React, { useState } from 'react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router-dom';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import Pager from '../../../components/ui/Pager';
import ViewTabs from '../../../components/ui/ViewTabs';
import { useTenant } from '../../../hooks/useTenant';
import { administrativeAuditService } from '../../../services/administrativeAudit.service';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { historyAuthor, historyLink, historyTitle } from './historyText';

const SIZE = 25;
const THEMES = [
  { value: 'TOUT', label: 'Tout' },
  { value: 'ARGENT', label: 'Argent' },
  { value: 'DEMANDES', label: 'Demandes' },
  { value: 'EQUIPE', label: 'Équipe' },
  { value: 'REGLAGES', label: 'Horaires et tarifs' },
];

/** Les lignes arrivent de la plus récente à la plus ancienne : un titre par jour suffit. */
const byDay = (lines) => lines.reduce((days, line) => {
  const day = String(line.date).slice(0, 10);
  if (days.at(-1)?.day !== day) days.push({ day, lines: [] });
  days.at(-1).lines.push(line);
  return days;
}, []);

function Line({ line }) {
  const link = historyLink(line);
  const changed = line.ancienMontant != null && line.montant != null && line.ancienMontant !== line.montant;
  return (
    <li className="row-item">
      <div>
        <p>{link ? <Link to={link}>{historyTitle(line)}</Link> : historyTitle(line)}</p>
        <small>{historyAuthor(line)}, {formatHeure(String(line.date).slice(11, 16))}</small>
        {changed ? <small>Avant : {formatCurrency(line.ancienMontant)}</small> : null}
      </div>
      {line.montant != null ? <span>{formatCurrency(line.montant)}</span> : null}
    </li>
  );
}

export default function ParishHistoryPage() {
  const { activeParish } = useTenant();
  const parishId = activeParish?.id;
  const [params, setParams] = useSearchParams();
  const [page, setPage] = useState(0);
  const theme = THEMES.some((item) => item.value === params.get('vue')) ? params.get('vue') : 'TOUT';
  const { data, isLoading, isPlaceholderData, error, refetch } = useQuery({
    queryKey: ['historique', parishId, theme, page],
    queryFn: () => administrativeAuditService.parishHistory(parishId, { theme, page, size: SIZE }),
    enabled: Boolean(parishId),
    placeholderData: keepPreviousData,
  });
  const lines = data?.content || [];

  return (
    <div className="stack">
      <PageHeader title="Historique" subtitle="Qui a fait quoi, et quand. Personne ne peut modifier ni effacer ces lignes." />
      <ViewTabs label="Actions affichées" options={THEMES} value={theme} onChange={(vue) => { setPage(0); setParams({ vue }, { replace: true }); }} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher l’historique.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !lines.length ? <p className="muted" role="status">Rien à afficher pour l’instant.</p> : null}
      <div className="stack" aria-busy={isPlaceholderData}>
        {byDay(lines).map(({ day, lines: ofDay }) => (
          <section key={day}>
            <h2>{majuscule(formatJour(day))}</h2>
            <ul className="rows">{ofDay.map((line) => <Line key={line.publicId} line={line} />)}</ul>
          </section>
        ))}
      </div>
      <Pager data={{ totalElements: data?.totalElements ?? 0, size: SIZE }} page={page} onChange={setPage} busy={isPlaceholderData} />
    </div>
  );
}
