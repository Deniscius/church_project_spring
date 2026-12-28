import React, { useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { useAuth } from '../../../hooks/useAuth';
import { useCollections, useCollectionSave } from '../../../hooks/queries/useCollections';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { ENTRY_STATES, entryTitle, groupLines, groupName } from '../../../utils/collections';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { parishTodayIso } from '../../../utils/parishCalendar';

/** Décisions qui demandent une explication, gardée avec le comptage. */
const DECISIONS = {
  retour: { title: 'Renvoyer à corriger', confirm: 'Renvoyer', label: 'Que faut-il corriger ?', done: 'Comptage renvoyé en brouillon.' },
  annuler: { title: 'Annuler ce comptage ?', confirm: 'Oui, annuler', label: 'Pourquoi l’annuler ?', done: 'Comptage annulé.', danger: true },
  'contre-ecriture': {
    title: 'Corriger un comptage validé',
    confirm: 'Annuler ces montants',
    label: 'Quelle est l’erreur ?',
    done: 'Annulation préparée. Une autre personne doit la valider ; comptez ensuite la bonne somme.',
  },
};

function DecisionDialog({ type, entry, save, onClose }) {
  const [reason, setReason] = useState('');
  const [postedOn, setPostedOn] = useState(parishTodayIso);
  const [operationId] = useState(() => crypto.randomUUID());
  const [problem, setProblem] = useState('');
  const text = DECISIONS[type];
  const reversal = type === 'contre-ecriture';
  const submit = () => {
    if (!reason.trim()) { setProblem('Écrivez la raison en quelques mots.'); return; }
    if (reversal && !postedOn) { setProblem('Choisissez la date.'); return; }
    setProblem('');
    save.mutate(
      (send) => send(`/${entry.id}/${type}`, 'POST', reversal ? { operationId, postedOn, reason: reason.trim() } : { version: entry.version, reason: reason.trim() }),
      { onSuccess: () => onClose(text.done) },
    );
  };
  return (
    <AppDialog open title={text.title} confirmLabel={text.confirm} cancelLabel="Revenir" danger={text.danger} busy={save.isPending} onCancel={() => onClose()} onConfirm={submit}>
      <div className="dialog-form">
        {reversal ? <p>Un comptage validé ne s’efface pas. Une ligne inverse de {formatCurrency(-entry.computedTotal)} sera ajoutée, puis validée par une autre personne.</p> : null}
        <div className="form-field">
          <label htmlFor="decision-reason">{text.label}</label>
          <AppInput id="decision-reason" maxLength={250} value={reason} onChange={(event) => setReason(event.target.value)} />
        </div>
        {reversal ? (
          <div className="form-field">
            <label htmlFor="decision-date">Date de la correction</label>
            <AppInput id="decision-date" type="date" max={parishTodayIso()} value={postedOn} onChange={(event) => setPostedOn(event.target.value)} />
          </div>
        ) : null}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}

function Entry({ parishId, month, entry, categories, closed }) {
  const { user } = useAuth();
  const { has } = usePermissions();
  const { state: arrival } = useLocation();
  const [info, setInfo] = useState(arrival?.info || '');
  const [decision, setDecision] = useState(null);
  const save = useCollectionSave(parishId);
  const canWrite = has(PERMISSIONS.COLLECTION_WRITE);
  const state = ENTRY_STATES[entry.status];
  const draft = entry.status === 'DRAFT' && canWrite && !closed;
  const ownWork = [entry.createdBy, entry.preparedBy, entry.submittedBy].includes(user?.id);
  const toCheck = entry.status === 'SUBMITTED' && has(PERMISSIONS.COLLECTION_VALIDATE) && !closed;
  const matches = entry.complete && entry.declaredTotal === entry.computedTotal;
  const decide = (type) => { save.reset(); setInfo(''); setDecision(type); };
  const step = (type, reason, done) => save.mutate(
    (send) => send(`/${entry.id}/${type}`, 'POST', { version: entry.version, reason }),
    { onSuccess: () => setInfo(done) },
  );

  return (
    <div className="stack">
      <PageHeader title={entryTitle(entry)} subtitle={majuscule(formatJour(entry.collectedOn))} backTo={`/admin/quetes?mois=${month}`} backLabel="Quêtes et recettes" />
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      <section>
        <div className="sum">
          <p className={state.due ? 'due' : 'muted'}>{state.label}</p>
          {entry.computedTotal == null ? <p>Il manque des montants.</p> : <strong>{formatCurrency(entry.computedTotal)}</strong>}
          {entry.status === 'DRAFT' && entry.complete && !matches ? (
            <p className="due">
              {entry.declaredTotal == null ? 'Il manque le total recompté.' : `Total recompté : ${formatCurrency(entry.declaredTotal)}, écart de ${formatCurrency(Math.abs(entry.declaredTotal - entry.computedTotal))}.`}
            </p>
          ) : null}
          {entry.status === 'SUBMITTED' && ownWork ? <p className="muted">Une autre personne doit le contrôler.</p> : null}
          {entry.reason && ['CANCELLED', 'DRAFT'].includes(entry.status) ? <p>{entry.reason}</p> : null}
        </div>
        {save.error && !decision ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        <div className="button-row">
          {draft && matches ? <AppButton loading={save.isPending} onClick={() => step('soumettre', 'Comptage terminé', 'Comptage envoyé. Une autre personne doit le contrôler.')}>Envoyer pour contrôle</AppButton> : null}
          {draft && !entry.reversalOf ? <Link className={`btn ${matches ? 'btn-secondary' : 'btn-primary'}`} to={`/admin/quetes/${month}/${entry.id}/modifier`}>{matches ? 'Modifier' : 'Compléter'}</Link> : null}
          {toCheck && !ownWork ? <AppButton loading={save.isPending} onClick={() => step('valider', 'Comptage contrôlé', 'Comptage validé.')}>Le compte est bon, valider</AppButton> : null}
          {toCheck && !entry.reversalOf ? <AppButton variant="secondary" disabled={save.isPending} onClick={() => decide('retour')}>Renvoyer à corriger</AppButton> : null}
        </div>
      </section>

      {groupLines(entry.lines).map((group) => (
        <section key={group.key}>
          <div className="section-head"><h2>{groupName(group)}</h2><span className="muted">{group.place}</span></div>
          <dl className="facts facts--amounts">
            {group.lines.map((line, index) => (
              <div key={`${line.categoryCode}-${index}`}>
                <dt>{categories.find((category) => category.code === line.categoryCode)?.label || line.categoryCode}</dt>
                <dd>{line.amount === '' ? 'À compléter' : formatCurrency(line.amount)}</dd>
              </div>
            ))}
          </dl>
        </section>
      ))}

      <div className="button-row">
        {canWrite && !closed && ['DRAFT', 'SUBMITTED'].includes(entry.status) ? <button type="button" className="text-action danger" onClick={() => decide('annuler')}>Annuler ce comptage</button> : null}
        {canWrite && entry.status === 'VALIDATED' && !entry.reversalOf ? <button type="button" className="text-action" onClick={() => decide('contre-ecriture')}>Signaler une erreur</button> : null}
      </div>
      {decision ? <DecisionDialog type={decision} entry={entry} save={save} onClose={(done) => { setDecision(null); if (done) setInfo(done); }} /> : null}
    </div>
  );
}

export default function CollectionPage() {
  const { month, id } = useParams();
  const navigate = useNavigate();
  const { activeParish } = useTenant();
  const { data, isLoading, error, refetch, isFetching } = useCollections(activeParish?.id, month);
  const entry = data?.entries.find((item) => item.id === id);
  if (entry) return <Entry parishId={activeParish.id} month={month} entry={entry} categories={data.categories} closed={data.closed} />;
  return (
    <div className="stack">
      <PageHeader title="Comptage" backTo="/admin/quetes" backLabel="Quêtes et recettes" />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher ce comptage.</LoadError> : null}
      {isLoading || isFetching ? <p className="muted">Chargement…</p> : null}
      {data && !isFetching ? (
        <p role="status">Ce comptage n’est plus dans ce mois. <button type="button" className="linkish" onClick={() => navigate('/admin/quetes')}>Voir les quêtes</button></p>
      ) : null}
    </div>
  );
}
