import React, { useState } from 'react';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import Chevron from '../../../components/ui/Chevron';
import ChoiceList from '../../../components/ui/ChoiceList';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { useCollections, useCollectionSave } from '../../../hooks/queries/useCollections';
import { useTenant } from '../../../hooks/useTenant';
import { isNative, momentLabel, MOMENTS, NATIVES_LABEL, newCode } from '../../../utils/collections';
import { parishTodayIso } from '../../../utils/parishCalendar';

/** Une ligne par quête ; les natifs des sept jours n’en font qu’une. */
function toRows(categories) {
  const rows = [];
  for (const category of categories) {
    const natives = isNative(category) ? rows.find((row) => row.natives) : null;
    if (natives) natives.items.push(category);
    else rows.push({ key: category.code, natives: isNative(category), label: isNative(category) ? NATIVES_LABEL : category.label, moment: category.moment, items: [category] });
  }
  return rows;
}

function NameDialog({ row, save, onClose }) {
  const [label, setLabel] = useState(row?.label || '');
  const [moment, setMoment] = useState(row?.moment || 'EVERY_MASS');
  const [problem, setProblem] = useState('');
  const send = (active, done) => save.mutate(
    (request) => request('/types', 'PUT', {
      categories: (row?.items || [{ code: newCode() }]).map((item) => ({ code: item.code, label: row?.natives ? item.label : label.trim(), moment, active })),
    }),
    { onSuccess: () => onClose(done) },
  );
  const submit = () => {
    if (!label.trim()) { setProblem('Écrivez le nom de la quête.'); return; }
    send(true, row ? 'Modification enregistrée.' : `« ${label.trim()} » est ajoutée.`);
  };
  return (
    <AppDialog open size="lg" title={row ? row.label : 'Ajouter une quête'} confirmLabel={row ? 'Enregistrer' : 'Ajouter'} cancelLabel="Revenir" busy={save.isPending} onCancel={() => onClose()} onConfirm={submit}>
      <div className="dialog-form">
        {row?.natives ? null : (
          <div className="form-field">
            <label htmlFor="collection-name">Nom</label>
            <AppInput id="collection-name" maxLength={100} value={label} onChange={(event) => { setProblem(''); setLabel(event.target.value); }} />
          </div>
        )}
        <ChoiceList legend="Quand la proposer au comptage ?" options={MOMENTS} value={moment} onChange={setMoment} />
        {row ? <button type="button" className="text-action danger" disabled={save.isPending} onClick={() => send(false, `« ${row.label} » n’est plus proposée. Les anciens comptages ne changent pas.`)}>Ne plus la proposer</button> : null}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}

export default function CollectionNamesPage() {
  const { activeParish } = useTenant();
  const { data, isLoading, error, refetch } = useCollections(activeParish?.id, parishTodayIso().slice(0, 7));
  const [edited, setEdited] = useState(null);
  const [info, setInfo] = useState('');
  const save = useCollectionSave(activeParish?.id);
  const categories = data?.categories || [];
  const removed = toRows(categories.filter((category) => category.active === false));
  const open = (row) => { save.reset(); setInfo(''); setEdited({ row }); };
  const putBack = (row) => save.mutate(
    (request) => request('/types', 'PUT', { categories: row.items.map((item) => ({ ...item, active: true })) }),
    { onSuccess: () => setInfo(`« ${row.label} » est de nouveau proposée.`) },
  );

  return (
    <div className="stack">
      <PageHeader title="Vos quêtes" subtitle="Les quêtes proposées quand vous comptez après une messe" backTo="/admin/quetes" backLabel="Quêtes et recettes" actions={data ? <AppButton onClick={() => open(null)}>Ajouter une quête</AppButton> : null} />
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher vos quêtes.</LoadError> : null}
      {save.error && !edited ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      <ul className="rows">
        {toRows(categories.filter((category) => category.active !== false)).map((row) => (
          <li key={row.key}>
            <button type="button" className="row-link" onClick={() => open(row)}>
              <span><strong>{row.label}</strong><small>{momentLabel(row.moment)}</small></span>
              <Chevron />
            </button>
          </li>
        ))}
      </ul>
      {removed.length ? (
        <details className="more">
          <summary>Quêtes retirées</summary>
          <ul className="rows">
            {removed.map((row) => (
              <li key={row.key} className="row-item">
                <div><p>{row.label}</p></div>
                <button type="button" className="text-action" disabled={save.isPending} aria-label={`Remettre ${row.label}`} onClick={() => putBack(row)}>Remettre</button>
              </li>
            ))}
          </ul>
        </details>
      ) : null}
      {edited ? <NameDialog row={edited.row} save={save} onClose={(done) => { setEdited(null); if (done) setInfo(done); }} /> : null}
    </div>
  );
}
