import React, { useState } from 'react';
import LoadError from '../../../components/ui/LoadError';
import ViewTabs from '../../../components/ui/ViewTabs';
import { useLife, useLifeSave } from '../../../hooks/queries/useParishLife';
import { formatJour } from '../../../utils/formatDate';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { KIND_NAMES, periodText, plural, reportPeriods, WHOLE_PARISH } from '../../../utils/programs';
import MoveDialog from './MoveDialog';

const COLUMNS = [['planned', 'Prévues'], ['held', 'Tenues'], ['moved', 'Reportées'], ['cancelled', 'Annulées']];

export default function GroupReport({ parishId, year, canEdit }) {
  const [choice, setChoice] = useState('courant');
  const [moved, setMoved] = useState(null);
  const periods = reportPeriods(parishTodayIso(), year);
  const period = periods.find(({ value }) => value === choice) || periods[0];
  const { data, error, isLoading, refetch } = useLife(parishId, `/bilan?from=${period.from}&to=${period.to}`, { placeholderData: (previous) => previous });
  const save = useLifeSave(parishId);
  const answer = (item, body, done) => save.mutate([`/agenda/${item.activityId}/${item.date}`, 'PUT', body], done ? { onSuccess: done } : undefined);
  return (
    <>
      <div className="no-print"><ViewTabs label="Période" options={periods} value={period.value} onChange={setChoice} /></div>
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher le bilan.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {save.error && !moved ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      {data?.toConfirm.length ? (
        <section className="no-print">
          <h2>À confirmer</h2>
          <ul className="rows">
            {data.toConfirm.map((item) => (
              <li key={`${item.activityId}${item.date}`} className="row-item confirm-line">
                <div><p><strong>{item.title}</strong></p><small>{[item.group, formatJour(item.date)].filter(Boolean).join(', ')}. A-t-elle eu lieu ?</small></div>
                {canEdit ? (
                  <div className="button-row">
                    <button type="button" className="btn btn-secondary btn-sm" disabled={save.isPending} aria-label={`Oui, ${item.title} a eu lieu`} onClick={() => answer(item, { outcome: 'HELD' })}>Oui</button>
                    <button type="button" className="btn btn-secondary btn-sm" disabled={save.isPending} aria-label={`${item.title} a été reportée`} onClick={() => { save.reset(); setMoved(item); }}>Reportée</button>
                    <button type="button" className="btn btn-secondary btn-sm" disabled={save.isPending} aria-label={`${item.title} a été annulée`} onClick={() => answer(item, { outcome: 'CANCELLED' })}>Annulée</button>
                  </div>
                ) : null}
              </li>
            ))}
          </ul>
        </section>
      ) : null}
      {data ? (
        <section>
          <div className="section-head"><h2>{periodText(period)}</h2>{data.groups.length ? <button type="button" className="text-action no-print" onClick={() => window.print()}>Imprimer</button> : null}</div>
          {data.groups.length ? (
            <table className="report">
              <thead><tr><th scope="col">Groupe</th>{COLUMNS.map(([key, label]) => <th key={key} scope="col">{label}</th>)}</tr></thead>
              <tbody>
                {data.groups.map((group) => (
                  <tr key={group.groupId || WHOLE_PARISH}>
                    <th scope="row">{group.name}<small>{[group.kind ? KIND_NAMES[group.kind] : 'Activités de tous', group.toConfirm ? `${plural(group.toConfirm, 'activité')} à confirmer` : ''].filter(Boolean).join(', ')}</small></th>
                    {COLUMNS.map(([key, label]) => <td key={key} data-label={label}>{group[key]}</td>)}
                  </tr>
                ))}
              </tbody>
            </table>
          ) : <p className="muted" role="status">Aucun groupe pour l’instant.</p>}
          {data.groups.length ? <p className="muted">Compté jusqu’à hier. Les rencontres habituelles comptent comme tenues, sauf si une absence ou un report est signalé dans l’agenda.</p> : null}
        </section>
      ) : null}
      {moved ? <MoveDialog item={moved} busy={save.isPending} error={save.error} onClose={() => setMoved(null)} onSubmit={(body) => answer(moved, body, () => setMoved(null))} /> : null}
    </>
  );
}
