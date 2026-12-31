import React, { useState } from 'react';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import RowButton from '../../../components/ui/RowButton';
import LoadError from '../../../components/ui/LoadError';
import MonthNav from '../../../components/ui/MonthNav';
import PageHeader from '../../../components/ui/PageHeader';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PERMISSIONS } from '../../../constants/roles';
import { usePastoral, usePastoralSave } from '../../../hooks/queries/usePastoral';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { formatDateShort, formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { lastDay } from '../../../utils/months';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { ACTIVITY_STATES, GROUP_KINDS, GROUP_SECTIONS, isCurrent, PERSON_KINDS, toCsv } from '../../../utils/pastoral';
import { ActivityDetails, ActivityForm } from './ActivityDialogs';
import { GroupForm, MandateForm, PersonForm, YearForm } from './PeopleDialogs';
import WordImport from './WordImport';
import './pastoral.css';

const TABS = {
  agenda: { label: 'Agenda', add: 'Ajouter une activité', dialog: 'activity', field: 'activities', what: 'une activité' },
  personnes: { label: 'Personnes', add: 'Ajouter une personne', dialog: 'person', field: 'people', what: 'une personne' },
  groupes: { label: 'Groupes', add: 'Ajouter un groupe', dialog: 'group', field: 'structures', what: 'un groupe' },
  annees: { label: 'Années', add: 'Ajouter une année', dialog: 'year', field: 'years' },
};

function Agenda({ data, onOpen }) {
  const cardOf = (id) => data.activities.find((card) => card.id === id);
  const undated = data.activities.filter((card) => !card.values.startsOn);
  const state = (value) => (value === 'CONFIRMED' ? null : <span className={`row-side row-state${value === 'DRAFT' ? ' due' : ''}`}>{ACTIVITY_STATES[value]}</span>);
  const hour = (item) => (item.startsAt ? formatHeure(item.startsAt.slice(11, 16)) : 'Heure à préciser');
  const days = data.occurrences.reduce((map, item) => map.set(item.date, [...(map.get(item.date) || []), item]), new Map());
  return (
    <>
      {data.occurrences.length ? [...days].map(([date, items]) => (
        <section key={date} className="agenda-day">
          <h2>{majuscule(formatJour(date))}</h2>
          <ul className="rows">
            {items.map((item) => (
              <RowButton key={item.activityId} onClick={() => onOpen(cardOf(item.activityId))}>
                <span>
                  <strong>{item.title}</strong>
                  <small>
                    {[hour(item), item.place].join(', ')}
                    {item.endsAt && item.endsAt.slice(0, 10) > item.date ? `, jusqu’au ${formatJour(item.endsAt.slice(0, 10))}` : ''}
                  </small>
                  {item.timing.startsWith('Célébration') ? <small className="due">La messe a changé de date : à vérifier</small> : null}
                </span>
                {state(item.state)}
              </RowButton>
            ))}
          </ul>
        </section>
      )) : <p className="muted" role="status">Rien de prévu ce mois-ci.</p>}
      {undated.length ? (
        <section>
          <h2>Date à fixer</h2>
          <ul className="rows">
            {undated.map((card) => <RowButton key={card.id} onClick={() => onOpen(card)}><span><strong>{card.values.title}</strong><small>{card.values.place}</small></span>{state(card.values.state)}</RowButton>)}
          </ul>
        </section>
      ) : null}
    </>
  );
}

function People({ data, today, canEdit, onOpen }) {
  const [search, setSearch] = useState('');
  const wanted = search.trim().toLocaleLowerCase('fr');
  const people = data.people.filter((card) => card.values.name.toLocaleLowerCase('fr').includes(wanted));
  const roles = (id) => data.mandates
    .filter((mandate) => mandate.values.participantId === id && isCurrent(mandate, today))
    .map((mandate) => `${mandate.values.responsibility}, ${data.structures.find((group) => group.id === mandate.values.structureId)?.values.name || ''}`);
  if (!data.people.length) return <p className="muted" role="status">Personne pour l’instant.</p>;
  return (
    <>
      {data.people.length > 7 ? <div className="find"><label className="sr-only" htmlFor="people-find">Chercher une personne</label><AppInput id="people-find" type="search" placeholder="Chercher une personne" value={search} onChange={(event) => setSearch(event.target.value)} /></div> : null}
      {people.length ? null : <p className="muted" role="status">Personne ne correspond à cette recherche.</p>}
      <ul className="rows">
        {people.map((card) => {
          const content = (
            <>
              <span><strong>{card.values.name}</strong><small>{roles(card.id).join(' ; ') || PERSON_KINDS[card.values.kind]}</small></span>
              {card.values.phone ? <span className="row-side row-when">{card.values.phone}</span> : null}
            </>
          );
          return canEdit ? <RowButton key={card.id} onClick={() => onOpen(card)}>{content}</RowButton> : <li key={card.id}><div className="row-link">{content}</div></li>;
        })}
      </ul>
    </>
  );
}

function Groups({ data, today, onOpen }) {
  const size = (id) => data.mandates.filter((mandate) => mandate.values.structureId === id && isCurrent(mandate, today)).length;
  const detail = (card) => [GROUP_KINDS[card.values.kind], size(card.id) ? `${size(card.id)} membre${size(card.id) > 1 ? 's' : ''}` : 'aucun membre indiqué'].join(', ');
  const rows = (cards) => (
    <ul className="rows">
      {cards.map((card) => <RowButton key={card.id} onClick={() => onOpen(card.id)}><span><strong>{card.values.name}</strong><small>{detail(card)}</small></span></RowButton>)}
    </ul>
  );
  const active = data.structures.filter((card) => card.values.active);
  const old = data.structures.filter((card) => !card.values.active);
  return (
    <>
      {active.length ? GROUP_SECTIONS.map(([title, kinds]) => {
        const cards = active.filter((card) => kinds.includes(card.values.kind)).sort((a, b) => kinds.indexOf(a.values.kind) - kinds.indexOf(b.values.kind));
        return cards.length ? <section key={title}><h2>{title}</h2>{rows(cards)}</section> : null;
      }) : <p className="muted" role="status">Ajoutez le CPP, le CPAE, les commissions, les chorales, les mouvements et les associations de la paroisse.</p>}
      {old.length ? <details className="more"><summary>Anciens groupes ({old.length})</summary>{rows(old)}</details> : null}
    </>
  );
}

function Group({ data, group, today, canEdit, onBack, open }) {
  const mandates = data.mandates.filter((card) => card.values.structureId === group.id);
  const rows = (cards) => (
    <ul className="rows">
      {cards.map((card) => {
        const { participantId, responsibility, startsOn, endsOn } = card.values;
        const content = (
          <span>
            <strong>{data.people.find((person) => person.id === participantId)?.values.name || 'Personne inconnue'}</strong>
            <small>{responsibility}, {endsOn ? `du ${formatDateShort(startsOn)} au ${formatDateShort(endsOn)}` : `depuis le ${formatDateShort(startsOn)}`}</small>
          </span>
        );
        return canEdit ? <RowButton key={card.id} onClick={() => open('mandate', card)}>{content}</RowButton> : <li key={card.id}><div className="row-link">{content}</div></li>;
      })}
    </ul>
  );
  const current = mandates.filter((card) => isCurrent(card, today));
  const past = mandates.filter((card) => !isCurrent(card, today));
  return (
    <section>
      <button type="button" className="text-action" onClick={onBack}>Tous les groupes</button>
      <div className="section-head">
        <h2>{group.values.name}</h2>
        {canEdit ? <button type="button" className="text-action" onClick={() => open('group', group)}>Modifier le groupe</button> : null}
      </div>
      <p className="muted">{GROUP_KINDS[group.values.kind]}{group.values.active ? '' : ', ancien groupe'}</p>
      {current.length ? rows(current) : <p className="muted" role="status">Aucun membre indiqué.</p>}
      {past.length ? <details className="more"><summary>Anciens membres ({past.length})</summary>{rows(past)}</details> : null}
    </section>
  );
}

function exportRows(tab, data) {
  const nameOf = (cards, id) => cards.find((card) => card.id === id)?.values.name || '';
  switch (tab) {
    case 'agenda': return [['Activité', 'Début', 'Fin', 'Lieu', 'État'], ...data.activities.map(({ values }) => [values.title, values.startsOn, values.endsOn, values.place, ACTIVITY_STATES[values.state]])];
    case 'personnes': return [['Nom', 'Type'], ...data.people.map(({ values }) => [values.name, PERSON_KINDS[values.kind]])];
    case 'groupes': return [
      ['Groupe', 'Type', 'En activité', 'Membre', 'Fonction', 'Depuis', 'Jusqu’au'],
      ...data.structures.flatMap((group) => {
        const head = [group.values.name, GROUP_KINDS[group.values.kind], group.values.active ? 'oui' : 'non'];
        const mandates = data.mandates.filter((card) => card.values.structureId === group.id);
        return mandates.length ? mandates.map(({ values }) => [...head, nameOf(data.people, values.participantId), values.responsibility, values.startsOn, values.endsOn]) : [head];
      }),
    ];
    default: return [['Année', 'Début', 'Fin'], ...data.years.map(({ values }) => [values.name, values.startsOn, values.endsOn])];
  }
}

function download(name, rows) {
  const url = URL.createObjectURL(new Blob(toCsv(rows), { type: 'text/csv;charset=utf-8' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/** Avec l’agenda commun, cette page ne garde que les membres et leurs responsabilités. */
function PastoralWorkspace({ parishId, membersOnly }) {
  const { has } = usePermissions();
  const today = parishTodayIso();
  const [month, setMonth] = useState(today.slice(0, 7));
  const [tab, setTab] = useState(membersOnly ? 'groupes' : 'agenda');
  const [groupId, setGroupId] = useState(null);
  const [dialog, setDialog] = useState(null);
  const { data, isLoading, error, refetch } = usePastoral(parishId, `${month}-01`, lastDay(month), { refetchInterval: 30_000 });
  const save = usePastoralSave(parishId, () => setDialog(null));
  const canEdit = has(PERMISSIONS.PASTORAL_MANAGE);
  const canPublish = has(PERMISSIONS.PASTORAL_PUBLISH);
  const view = TABS[tab];
  const tabs = Object.entries(TABS).filter(([value]) => !membersOnly || ['groupes', 'personnes'].includes(value));
  const group = tab === 'groupes' ? data?.structures.find((card) => card.id === groupId) : null;
  const open = (type, card, extra = {}) => { save.reset(); setDialog({ type, card, ...extra }); };
  const close = () => setDialog(null);
  // Une activité appartient toujours à une année : la première fois, on commence par elle.
  const noYear = Boolean(data) && !data.years.length && tab === 'agenda';
  const shared = { data, save, onClose: close, card: dialog?.card, imported: dialog?.imported };
  const add = noYear ? { label: 'Indiquer l’année pastorale', run: () => open('year') }
    : group ? { label: 'Ajouter un membre', run: () => open('mandate') }
      : { label: view.add, run: () => open(view.dialog) };

  return (
    <div className="stack">
      <PageHeader
        title={membersOnly ? 'Membres et responsabilités' : 'Vie pastorale'}
        subtitle={membersOnly ? 'Qui fait partie de chaque groupe, et à quel titre' : 'L’agenda, les conseils, les commissions, les mouvements et les chorales'}
        backTo={membersOnly ? '/admin/groupes?vue=groupes' : undefined}
        backLabel={membersOnly ? 'Groupes et chorales' : undefined}
        actions={canEdit && data && !(membersOnly && tab === 'groupes' && !group) ? <AppButton onClick={add.run}>{add.label}</AppButton> : null}
      />
      <ViewTabs label={membersOnly ? 'Membres' : 'Vie pastorale'} options={tabs.map(([value, item]) => ({ value, label: item.label }))} value={tab} onChange={(next) => { setTab(next); setGroupId(null); }} />
      {tab === 'agenda' ? <MonthNav month={month} onChange={setMonth} /> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher la vie pastorale.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data ? (
        <>
          {noYear ? <p role="status">Pour commencer, indiquez quand débute et finit l’année pastorale.</p> : null}
          {tab === 'agenda' && !noYear ? <Agenda data={data} onOpen={(card) => open('details', card)} /> : null}
          {tab === 'personnes' ? <People data={data} today={today} canEdit={canEdit} onOpen={(card) => open('person', card)} /> : null}
          {tab === 'groupes' && !group ? <Groups data={data} today={today} onOpen={setGroupId} /> : null}
          {group ? <Group data={data} group={group} today={today} canEdit={canEdit} onBack={() => setGroupId(null)} open={open} /> : null}
          {tab === 'annees' ? (
            data.years.length ? (
              <ul className="rows">
                {data.years.map((card) => {
                  const content = <span><strong>{card.values.name}</strong><small>Du {formatDateShort(card.values.startsOn)} au {formatDateShort(card.values.endsOn)}</small></span>;
                  return canEdit ? <RowButton key={card.id} onClick={() => open('year', card)}>{content}</RowButton> : <li key={card.id}><div className="row-link">{content}</div></li>;
                })}
              </ul>
            ) : <p className="muted" role="status">Aucune année pour l’instant.</p>
          ) : null}
          {group || noYear ? null : (
            <details className="more" key={tab}>
              <summary>{canEdit && view.what ? 'Reprendre un document ou exporter' : 'Exporter'}</summary>
              {canEdit && view.what ? <WordImport parishId={parishId} what={view.what} onPick={(text) => open(view.dialog, { values: { [tab === 'agenda' ? 'title' : 'name']: text.slice(0, 150) } }, { imported: true })} /> : null}
              {data[view.field].length ? <AppButton variant="secondary" onClick={() => download(`vie-pastorale-${tab}.csv`, exportRows(tab, data))}>Télécharger pour Excel</AppButton> : null}
            </details>
          )}
        </>
      ) : null}
      {dialog?.type === 'activity' ? <ActivityForm {...shared} parishId={parishId} /> : null}
      {dialog?.type === 'details' ? <ActivityDetails {...shared} canEdit={canEdit} canPublish={canPublish} onEdit={() => open('activity', dialog.card)} /> : null}
      {dialog?.type === 'person' ? <PersonForm {...shared} /> : null}
      {dialog?.type === 'group' ? <GroupForm {...shared} /> : null}
      {dialog?.type === 'mandate' ? <MandateForm {...shared} structureId={groupId} today={today} /> : null}
      {dialog?.type === 'year' ? <YearForm {...shared} today={today} /> : null}
    </div>
  );
}

export default function PastoralPage() {
  const { activeParish } = useTenant();
  return activeParish?.id ? <PastoralWorkspace key={activeParish.id} parishId={activeParish.id} membersOnly={Boolean(activeParish.parishLife)} /> : null;
}
