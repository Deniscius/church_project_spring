import React, { useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import MonthNav from '../../../components/ui/MonthNav';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { useCollectionReport, useCollections, useCollectionSave } from '../../../hooks/queries/useCollections';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { collectionRequest } from '../../../services/collections.service';
import { ENTRY_STATES, entryTitle } from '../../../utils/collections';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, formatPart, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { isMonth, lastDay } from '../../../utils/months';
import { parishTodayIso } from '../../../utils/parishCalendar';

const plural = (count, word) => `${count} ${word}${count > 1 ? 's' : ''}`;
const monthName = (month) => formatPart(`${month}-15`, { month: 'long', year: 'numeric' });

function Report({ parishId, month }) {
  const [from, setFrom] = useState(`${month}-01`);
  const [to, setTo] = useState(lastDay(month));
  const report = useCollectionReport(parishId, from, to);
  const save = useMutation({
    mutationFn: () => collectionRequest(parishId, `/rapport.csv?from=${from}&to=${to}`, 'GET', undefined, 'blob'),
    onSuccess: (blob) => {
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = `quetes-${from}-${to}.csv`;
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    },
  });
  const months = new Set((report.data?.rows || []).map((row) => row.month)).size;

  return (
    <div className="dialog-form">
      <div className="field-pair">
        <div className="form-field">
          <label htmlFor="report-from">Du</label>
          <AppInput id="report-from" type="date" value={from} onChange={(event) => event.target.value && setFrom(event.target.value)} />
        </div>
        <div className="form-field">
          <label htmlFor="report-to">Au</label>
          <AppInput id="report-to" type="date" min={from} value={to} onChange={(event) => event.target.value && setTo(event.target.value)} />
        </div>
      </div>
      {report.error ? <p className="alert-error" role="alert">{report.error.message}</p> : null}
      {report.data?.rows.length ? (
        <>
          <ul className="rows">
            {report.data.rows.map((row) => (
              <li key={`${row.month}-${row.category}-${row.celebrationTime}-${row.place}`} className="row-item">
                <div>
                  <p>{row.category}</p>
                  <small>{[months > 1 ? majuscule(monthName(row.month)) : '', formatHeure(row.celebrationTime), row.place].filter(Boolean).join(', ')}</small>
                </div>
                <strong>{formatCurrency(row.total)}</strong>
              </li>
            ))}
            <li className="row-item"><div><p><strong>Total validé</strong></p></div><strong>{formatCurrency(report.data.total)}</strong></li>
          </ul>
          <div><AppButton variant="secondary" loading={save.isPending} onClick={() => save.mutate()}>Télécharger pour Excel</AppButton></div>
        </>
      ) : <p className="muted">{report.isLoading ? 'Chargement…' : 'Aucune recette validée sur cette période.'}</p>}
      {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
    </div>
  );
}

function Categories({ parishId, categories }) {
  const [label, setLabel] = useState('');
  const save = useCollectionSave(parishId, { onSuccess: () => setLabel('') });
  const submit = (event) => {
    event.preventDefault();
    if (!label.trim()) return;
    const code = `C_${crypto.randomUUID().replaceAll('-', '').toUpperCase()}`;
    save.mutate((send) => send('/categories', 'PUT', { code, label: label.trim() }));
  };
  return (
    <div className="dialog-form">
      <p>{categories.map((category) => category.label).join(', ')}.</p>
      <form className="find" onSubmit={submit}>
        <label htmlFor="category-name">Ajouter un type de recette</label>
        <div>
          <AppInput id="category-name" maxLength={100} value={label} onChange={(event) => setLabel(event.target.value)} />
          <AppButton type="submit" variant="secondary" loading={save.isPending}>Ajouter</AppButton>
        </div>
      </form>
      {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
    </div>
  );
}

export default function CollectionsPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const { state: arrival } = useLocation();
  const [params, setParams] = useSearchParams();
  const [closing, setClosing] = useState(false);
  const thisMonth = parishTodayIso().slice(0, 7);
  const month = isMonth(params.get('mois')) ? params.get('mois') : thisMonth;
  const parishId = activeParish?.id;
  const { data, isLoading, error, refetch, isPlaceholderData } = useCollections(parishId, month);
  const close = useCollectionSave(parishId, { onSuccess: () => setClosing(false) });
  const canWrite = has(PERMISSIONS.COLLECTION_WRITE);

  const entries = data?.entries || [];
  const waiting = (status) => entries.filter((entry) => entry.status === status).length;
  const validated = entries.filter((entry) => entry.status === 'VALIDATED').reduce((sum, entry) => sum + (entry.computedTotal || 0), 0);
  const pending = [
    waiting('SUBMITTED') ? `${waiting('SUBMITTED')} à contrôler` : '',
    waiting('DRAFT') ? plural(waiting('DRAFT'), 'brouillon') : '',
  ].filter(Boolean);

  return (
    <div className="stack">
      <PageHeader
        title="Quêtes et recettes"
        subtitle="L’argent liquide compté après les messes"
        actions={canWrite && data && !data.closed ? <Link className="btn btn-primary" to={`/admin/quetes/nouveau?mois=${month}`}>Compter une quête</Link> : null}
      />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      <MonthNav month={month} max={thisMonth} onChange={(mois) => setParams({ mois }, { replace: true })} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les quêtes.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data ? (
        <div className="stack" aria-busy={isPlaceholderData}>
          <div className="sum">
            <p>Validé ce mois-là</p>
            <strong>{formatCurrency(validated)}</strong>
            {pending.length ? <p className="due">{pending.join(', ')}</p> : null}
            {data.closed ? <p className="muted">Mois clôturé : plus rien ne peut y être ajouté.</p> : null}
          </div>
          {entries.length ? (
            <ul className="rows">
              {entries.map((entry) => {
                const state = ENTRY_STATES[entry.status];
                return (
                  <li key={entry.id}>
                    <Link className="row-link row-link--wide" to={`/admin/quetes/${month}/${entry.id}`}>
                      <span><strong>{entryTitle(entry)}</strong><small>{majuscule(formatJour(entry.collectedOn))}</small></span>
                      <span className={`row-side row-state${state.due ? ' due' : ''}`}>{state.label}</span>
                      <span className="row-side row-amount">{entry.computedTotal == null ? 'Incomplet' : formatCurrency(entry.computedTotal)}</span>
                      <Chevron />
                    </Link>
                  </li>
                );
              })}
            </ul>
          ) : <p className="muted" role="status">Aucun comptage ce mois-là.</p>}
          <div>
            <details className="more"><summary>Rapport et fichier Excel</summary><Report key={month} parishId={parishId} month={month} /></details>
            {canWrite ? <details className="more"><summary>Types de recettes</summary><Categories parishId={parishId} categories={data.categories} /></details> : null}
          </div>
          {has(PERMISSIONS.COLLECTION_CLOSE) && !data.closed && month < thisMonth ? (
            <div><AppButton variant="secondary" onClick={() => { close.reset(); setClosing(true); }}>Clôturer {monthName(month)}</AppButton></div>
          ) : null}
        </div>
      ) : null}
      <AppDialog
        open={closing}
        title={`Clôturer ${monthName(month)} ?`}
        confirmLabel="Oui, clôturer"
        cancelLabel="Revenir"
        danger
        busy={close.isPending}
        onCancel={() => setClosing(false)}
        onConfirm={() => close.mutate((send) => send(`/cloture?month=${month}-01`, 'POST'))}
      >
        <p>C’est définitif : aucune quête ne pourra plus y être ajoutée ni corrigée.</p>
        {close.error ? <p className="alert-error" role="alert">{close.error.message}</p> : null}
      </AppDialog>
    </div>
  );
}
