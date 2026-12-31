import React, { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import GroupChoice from '../../../components/catechism/GroupChoice';
import PersonForm from '../../../components/catechism/PersonForm';
import AppDialog from '../../../components/ui/AppDialog';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { useCatechism, useCatechismSave } from '../../../hooks/queries/useCatechism';
import { useTenant } from '../../../hooks/useTenant';
import { fullName, journey, SACRAMENT_NAMES, WORRYING, yearName } from '../../../utils/catechism';
import { formatDate } from '../../../utils/formatDate';
import { parseStoredPhone } from '../../../utils/phone';
import { plural } from '../../../utils/programs';

function baptismText({ baptism, baptisedOn, baptisedAt }) {
  if (baptism === 'NO') return 'Pas encore baptisé(e)';
  if (baptism === 'UNKNOWN') return 'À vérifier';
  return [baptisedOn ? formatDate(baptisedOn) : 'Oui', baptisedAt].filter(Boolean).join(', ');
}

export default function CatechismPersonPage() {
  const { personId } = useParams();
  const navigate = useNavigate();
  const { activeParish } = useTenant();
  const parishId = activeParish?.id;
  const [mode, setMode] = useState('');
  const [groupId, setGroupId] = useState(null);
  const [reason, setReason] = useState('');
  const { data: person, error, isLoading, refetch } = useCatechism(parishId, `/personnes/${personId}`);
  const { data: overview } = useCatechism(parishId, '');
  const save = useCatechismSave(parishId);
  const open = (next) => { save.reset(); setMode(next); };
  const done = () => setMode('');
  const path = `/personnes/${personId}`;
  const current = person?.steps[0];
  const adult = current?.path === 'ADULT';
  const enrolledNow = current && overview && current.year >= overview.year;
  const facts = person ? [
    ['Baptême', baptismText(person), person.baptism !== 'YES'],
    ['Présences', current?.sessions ? `${current.sessions - current.absences} sur ${current.sessions}${person.absentInRow >= WORRYING ? `, absent ${person.absentInRow} fois de suite` : ''}` : 'Aucun appel pour l’instant', person.absentInRow >= WORRYING],
    ['Catéchiste', current?.teachers.join(', ') || 'À trouver', !current?.teachers.length],
    [adult ? 'À prévenir' : 'Parent', person.guardianName || person.guardianPhone ? <>{person.guardianName}{person.guardianPhone ? <> <a className="linkish" href={`tel:${person.guardianPhone}`}>{parseStoredPhone(person.guardianPhone).national}</a></> : null}</> : (adult ? 'Non indiquée' : 'À noter'), !adult && !person.guardianPhone],
    ['Accord', person.guardianConsent ? 'Donné' : 'À demander', !person.guardianConsent],
    ...person.sacraments.map(({ kind, receivedOn, admittedBy }) => [SACRAMENT_NAMES[kind], receivedOn ? `Reçu le ${formatDate(receivedOn)}` : `Admis par ${admittedBy}`]),
  ] : [];

  return (
    <div className="stack">
      <PageHeader
        title={person ? fullName(person) : 'Fiche'}
        subtitle={person ? [current?.group, person.birthDate ? `né(e) le ${formatDate(person.birthDate)}` : ''].filter(Boolean).join(', ') : ' '}
        backTo={current ? `/admin/catechese/groupe/${current.groupId}` : '/admin/catechese?vue=inscrits'}
        backLabel={current?.group || 'Inscrits'}
      />
      {error ? <LoadError onRetry={refetch}>{error.status === 404 ? error.message : 'Impossible d’afficher cette fiche.'}</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {person && mode === 'modifier' ? <PersonForm person={person} adult={adult} submitLabel={() => 'Enregistrer'} busy={save.isPending} error={save.error} onSubmit={(values) => save.mutate([path, 'PUT', values], { onSuccess: done })} onCancel={done} /> : null}
      {person && mode !== 'modifier' ? (
        <>
          {person.leftOn ? <p className="alert-info">A quitté la catéchèse le {formatDate(person.leftOn)}{person.leftReason ? ` : ${person.leftReason}` : ''}.</p> : null}
          {overview && current && !person.leftOn ? (
            <ol className="journey" aria-label="Parcours">
              {journey(person, overview.settings).map((step) => <li key={step.key} data-state={step.state}><strong>{step.label}</strong><small>{step.detail}</small></li>)}
            </ol>
          ) : null}
          <dl className="facts">{facts.map(([label, value, due]) => <div key={label}><dt>{label}</dt><dd className={due ? 'due' : undefined}>{value}</dd></div>)}</dl>
          <div className="button-row">
            <button type="button" className="btn btn-secondary" onClick={() => open('modifier')}>Modifier la fiche</button>
            <button type="button" className="btn btn-secondary" onClick={() => { setGroupId(enrolledNow ? current.groupId : null); open('groupe'); }}>{enrolledNow && !person.leftOn ? 'Changer de groupe' : 'Réinscrire'}</button>
          </div>
          {person.steps.length > 1 ? (
            <details className="more"><summary>Années précédentes</summary><ul className="rows">{person.steps.slice(1).map((step) => <li key={step.year} className="row-item"><div><p><strong>{step.group}</strong></p><small>{yearName(step.year)}, {step.result === 'REPEAT' ? 'année refaite' : 'terminée'}{step.sessions ? `, ${plural(step.absences, 'absence')} sur ${step.sessions}` : ''}</small></div></li>)}</ul></details>
          ) : null}
          {person.leftOn ? null : (
            <details className="more"><summary>La personne s’en va, ou la fiche est une erreur</summary>
              <div className="button-row">
                <button type="button" className="text-action" onClick={() => open('depart')}>Noter son départ</button>
                {person.removable ? <button type="button" className="text-action danger" onClick={() => open('supprimer')}>Supprimer la fiche</button> : null}
              </div>
            </details>
          )}
        </>
      ) : null}
      {mode === 'groupe' ? (
        <AppDialog open size="lg" title={enrolledNow && !person.leftOn ? 'Changer de groupe' : `Réinscrire pour ${yearName(overview.year)}`} confirmLabel="Enregistrer" busy={save.isPending} onCancel={done} onConfirm={() => (groupId ? save.mutate([`${path}/groupe`, 'PUT', { groupId }], { onSuccess: done }) : null)}>
          <div className="dialog-form">
            {overview.groups.length ? <GroupChoice groups={overview.groups} value={groupId} onChange={setGroupId} /> : <p>Ajoutez d’abord un groupe dans <Link to="/admin/catechese">la page Catéchèse</Link>.</p>}
            <p className="muted">Ses présences et ses années passées restent sur sa fiche.</p>
            {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
          </div>
        </AppDialog>
      ) : null}
      {mode === 'depart' ? (
        <AppDialog open title={`${fullName(person)} s’en va ?`} confirmLabel="Noter le départ" busy={save.isPending} promptLabel="Pourquoi ? (facultatif)" promptPlaceholder="Ex. Change de paroisse" promptValue={reason} onPromptChange={setReason} onCancel={done} onConfirm={() => save.mutate([`${path}/depart`, 'PUT', { on: null, reason: reason.trim().slice(0, 200) || null }], { onSuccess: done })}>
          <p>La fiche est gardée. Vous pourrez réinscrire la personne plus tard.</p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
      {mode === 'supprimer' ? (
        <AppDialog open danger title={`Supprimer la fiche de ${fullName(person)} ?`} confirmLabel="Oui, supprimer" cancelLabel="Garder" busy={save.isPending} onCancel={done} onConfirm={() => save.mutate([path, 'DELETE'], { onSuccess: () => navigate('/admin/catechese?vue=inscrits', { replace: true }) })}>
          <p>À faire seulement si elle a été créée par erreur. Elle ne pourra pas être retrouvée.</p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
    </div>
  );
}
