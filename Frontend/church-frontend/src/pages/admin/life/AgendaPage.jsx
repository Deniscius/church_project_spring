import React, { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import '../../../components/life/life.css';
import ActivityForm from '../../../components/life/ActivityForm';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { useLife, useLifeSave } from '../../../hooks/queries/useParishLife';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { addDays } from '../../../utils/celebrationSlots';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { asInput, conflictText, mondayOf, placeText, timeOf, UNKNOWN_PLACE, weekText, WHOLE_PARISH } from '../../../utils/programs';
import MoveDialog from './MoveDialog';

const MASSES = 'messes';
const CATECHISM = 'catechese';
const USUAL_PLACES = ['Chapelle', 'Église', 'Salle paroissiale'];
const isDate = (value) => /^\d{4}-\d{2}-\d{2}$/.test(value || '') && !Number.isNaN(Date.parse(value));

function outcomeText(item) {
  if (item.movedFrom) return `Prévue ${formatJour(item.movedFrom)}`;
  if (item.outcome === 'CANCELLED') return 'Annulée';
  if (item.outcome === 'MOVED') return item.movedTo ? `Reportée au ${formatJour(item.movedTo)}` : 'Reportée, date à fixer';
  return '';
}

const details = (item) => [item.group, item.place && item.place !== UNKNOWN_PLACE ? placeText(item.place) : '', item.days > 1 ? `jour ${item.day} sur ${item.days}` : ''].filter(Boolean).join(', ');
const off = (item) => ['CANCELLED', 'MOVED'].includes(item.outcome);

function Row({ item, onOpen }) {
  const content = (
    <>
      <span className="row-time">{item.time ? timeOf(item.time) : item.days > 1 ? 'Journée' : '–'}</span>
      <span><strong>{item.title}</strong><small>{majuscule(details(item))}</small></span>
      {outcomeText(item) ? <span className="row-side due">{outcomeText(item)}</span> : null}
    </>
  );
  const name = `row-link agenda-line${off(item) ? ' agenda-line--off' : ''}`;
  return <li>{item.source === 'ACTIVITY' ? <button type="button" className={name} onClick={() => onOpen(item)}>{content}<Chevron /></button> : <div className={name}>{content}</div>}</li>;
}

/** Une date de l’agenda : ce qu’elle est, et ce qu’il en est advenu. */
function ItemDialog({ item, today, canEdit, canSeePrograms, save, onMove, onClose }) {
  const planned = item.movedFrom || (item.recurring ? item.date : addDays(item.date, 1 - item.day));
  const note = (outcome) => save.mutate([`/agenda/${item.id}/${planned}`, 'PUT', { outcome }], { onSuccess: onClose });
  const known = item.movedFrom || item.outcome;
  const facts = [
    ['Date', majuscule(formatJour(item.date))], ['Heure', item.time ? `${timeOf(item.time)}${item.endTime ? ` à ${timeOf(item.endTime)}` : ''}` : 'À préciser'],
    ['Lieu', item.place], ['Groupe', item.group || 'Toute la paroisse'], ['Suivi', item.outcome === 'HELD' ? 'A eu lieu' : outcomeText(item)],
  ].filter(([, value]) => value);
  return (
    <AppDialog open title={item.title} cancelLabel="Fermer" hideConfirm onCancel={onClose}>
      <dl className="facts">{facts.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl>
      {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      {canEdit ? (
        <div className="button-row">
          {known ? <button type="button" className="btn btn-secondary" disabled={save.isPending} onClick={() => note(null)}>Remettre comme prévu</button> : (
            <>
              {planned <= today && !item.recurring ? <button type="button" className="btn btn-secondary" disabled={save.isPending} onClick={() => note('HELD')}>Elle a eu lieu</button> : null}
              <button type="button" className="btn btn-secondary" disabled={save.isPending} onClick={() => onMove({ ...item, date: planned })}>Reporter</button>
              <button type="button" className="btn btn-secondary" disabled={save.isPending} onClick={() => note('CANCELLED')}>{item.recurring ? 'Annuler cette date' : 'Annuler'}</button>
            </>
          )}
        </div>
      ) : null}
      {canSeePrograms ? <p><Link className="text-action" to={`/admin/groupes/programme/${item.groupId || WHOLE_PARISH}`}>Voir le programme</Link></p> : null}
    </AppDialog>
  );
}

export default function AgendaPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const [params, setParams] = useSearchParams();
  const [filter, setFilter] = useState('');
  const [dialog, setDialog] = useState(null);
  const [groupId, setGroupId] = useState('');
  const [notice, setNotice] = useState(null);
  const parishId = activeParish?.id;
  const today = parishTodayIso();
  const monday = mondayOf(isDate(params.get('semaine')) ? params.get('semaine') : today);
  const { data, error, isLoading, isPlaceholderData, refetch } = useLife(parishId, `/agenda?from=${monday}&to=${addDays(monday, 6)}`, { placeholderData: (previous) => previous });
  const save = useLifeSave(parishId);
  const canEdit = has(PERMISSIONS.PASTORAL_MANAGE);
  const open = (next) => { save.reset(); setNotice(null); setDialog(next); };
  const go = (date) => setParams(mondayOf(date) === mondayOf(today) ? {} : { semaine: date }, { replace: true });
  const shown = (data?.items || []).filter((item) => !filter || (filter === MASSES ? item.source === 'MASS' : filter === CATECHISM ? item.source === 'CATECHISM' : filter === WHOLE_PARISH ? item.source === 'ACTIVITY' && !item.groupId : item.groupId === filter));
  const days = shown.reduce((map, item) => map.set(item.date, [...(map.get(item.date) || []), item]), new Map());
  const add = (values) => save.mutate([`/programmes/${groupId || WHOLE_PARISH}/lignes`, 'POST', { lines: [asInput(values)] }], {
    onSuccess: ([line]) => {
      setDialog(null);
      if (line.startsOn && line.frequency === 'ONCE') go(line.startsOn);
      setNotice(line.state === 'CONFIRMED' ? { text: `« ${line.title} » est dans l’agenda.` } : {
        text: line.conflict ? `« ${line.title} » attend dans le programme. ${conflictText(line.conflict)}` : `« ${line.title} » paraîtra dans l’agenda quand ${line.startsOn ? 'le curé ou un vicaire l’aura validée' : 'sa date sera fixée'}.`,
        to: `/admin/groupes/programme/${groupId || WHOLE_PARISH}`,
      });
    },
  });

  return (
    <div className="stack">
      <PageHeader title="Agenda" subtitle="Les messes et les activités de tous les groupes" actions={canEdit ? <AppButton onClick={() => open({ kind: 'add' })}>Ajouter une activité</AppButton> : null} />
      {notice ? <p className={notice.to ? 'alert-info' : 'alert-success'} role="status">{notice.text} {notice.to ? <Link to={notice.to}>Voir le programme</Link> : null}</p> : null}
      <div className="week-bar">
        <button type="button" className="btn btn-secondary week-previous no-print" aria-label="Semaine précédente" onClick={() => go(addDays(monday, -7))}><Chevron /></button>
        <h2 aria-live="polite">{weekText(monday)}</h2>
        <button type="button" className="btn btn-secondary no-print" aria-label="Semaine suivante" onClick={() => go(addDays(monday, 7))}><Chevron /></button>
        {monday === mondayOf(today) ? null : <button type="button" className="text-action no-print" onClick={() => go(today)}>Cette semaine</button>}
        <select className="select no-print" aria-label="Choisir un groupe" value={filter} onChange={(event) => setFilter(event.target.value)}>
          <option value="">Tout afficher</option>
          <option value={MASSES}>Messes</option>
          {activeParish?.catechism ? <option value={CATECHISM}>Catéchèse</option> : null}
          <option value={WHOLE_PARISH}>Toute la paroisse</option>
          {(data?.groups || []).map((group) => <option key={group.id} value={group.id}>{group.name}</option>)}
        </select>
        <button type="button" className="text-action no-print" onClick={() => window.print()}>Imprimer</button>
      </div>
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher l’agenda.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !shown.length ? <p className="muted" role="status">Rien de prévu cette semaine{filter ? ' pour ce choix' : ''}.</p> : null}
      <div className="week-days" aria-busy={isPlaceholderData}>
        {[...days].map(([date, items]) => (
          <section key={date}>
            <h2>{majuscule(formatJour(date))}{date === today ? ', aujourd’hui' : ''}</h2>
            <ul className="rows">{items.map((item, index) => <Row key={`${item.id}${item.time}${index}`} item={item} onOpen={(picked) => open({ kind: 'item', item: picked })} />)}</ul>
          </section>
        ))}
      </div>
      {dialog?.kind === 'item' ? <ItemDialog item={dialog.item} today={today} canEdit={canEdit} canSeePrograms={has(PERMISSIONS.PASTORAL_READ)} save={save} onMove={(item) => open({ kind: 'move', item })} onClose={() => setDialog(null)} /> : null}
      {dialog?.kind === 'move' ? <MoveDialog item={dialog.item} busy={save.isPending} error={save.error} onClose={() => setDialog(null)} onSubmit={(body) => save.mutate([`/agenda/${dialog.item.id}/${dialog.item.date}`, 'PUT', body], { onSuccess: () => { setDialog(null); if (body.movedTo) go(body.movedTo); } })} /> : null}
      {dialog?.kind === 'add' ? (
        <ActivityForm
          year={null}
          places={USUAL_PLACES}
          title="Ajouter une activité"
          confirmLabel="Ajouter à l’agenda"
          busy={save.isPending}
          error={save.error}
          onClose={() => setDialog(null)}
          onSubmit={add}
          before={(
            <div className="form-field">
              <label htmlFor="line-group">Qui l’organise ?</label>
              <select id="line-group" className="select" value={groupId} onChange={(event) => setGroupId(event.target.value)}>
                <option value="">Toute la paroisse</option>
                {(data?.groups || []).map((group) => <option key={group.id} value={group.id}>{group.name}</option>)}
              </select>
            </div>
          )}
        />
      ) : null}
    </div>
  );
}
