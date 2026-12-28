import React, { useState } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { useCollections, useCollectionSave } from '../../../hooks/queries/useCollections';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { liturgyRequest } from '../../../services/liturgy.service';
import { groupLines, groupName, isNative, NATIVES_LABEL, newCode, newGroup, toLines, totalOf } from '../../../utils/collections';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { isMonth, lastDay } from '../../../utils/months';
import { parishTodayIso } from '../../../utils/parishCalendar';
import './collections.css';

const digits = (value) => value.replace(/\D/g, '').slice(0, 12);

function AmountField({ id, label, value, onChange }) {
  return (
    <div className="amount-field">
      <AppInput id={id} inputMode="numeric" autoComplete="off" aria-label={label} value={value} onChange={(event) => onChange(digits(event.target.value))} />
      <span aria-hidden="true">F CFA</span>
    </div>
  );
}

/** Une quête de plus : l’une de celles de la paroisse, ou une nouvelle à nommer. */
function AddCollection({ parishId, categories, taken, onAdd }) {
  const [open, setOpen] = useState(false);
  const [name, setName] = useState('');
  const save = useCollectionSave(parishId);
  const left = categories.filter((category) => category.active !== false && !taken.includes(category.code));
  const natives = left.filter(isNative);
  const add = (codes) => { onAdd(codes); setOpen(false); setName(''); };
  const create = () => {
    const label = name.trim();
    if (!label) return;
    const known = left.find((category) => category.label.toLocaleLowerCase('fr') === label.toLocaleLowerCase('fr'));
    if (known) { add([known.code]); return; }
    save.mutate((send) => send('/types', 'PUT', { categories: [{ code: newCode(), label, moment: 'ON_DEMAND', active: true }] }), {
      onSuccess: (all) => add([all.find((category) => category.active && category.label.toLocaleLowerCase('fr') === label.toLocaleLowerCase('fr')).code]),
    });
  };
  if (!open) return <button type="button" className="text-action" onClick={() => setOpen(true)}>Ajouter une quête</button>;
  return (
    <div className="add-collection">
      {left.length ? (
        <div className="view-tabs" role="group" aria-label="Quête à ajouter">
          {left.filter((category) => !isNative(category)).map((category) => <button key={category.code} type="button" onClick={() => add([category.code])}>{category.label}</button>)}
          {natives.length ? <button type="button" onClick={() => add(natives.map((category) => category.code))}>{NATIVES_LABEL}</button> : null}
        </div>
      ) : null}
      <div className="find">
        <label htmlFor="new-collection">Une autre quête ? Donnez-lui un nom</label>
        <div>
          <AppInput
            id="new-collection"
            maxLength={100}
            value={name}
            onChange={(event) => setName(event.target.value)}
            onKeyDown={(event) => { if (event.key === 'Enter') { event.preventDefault(); create(); } }}
          />
          <AppButton variant="secondary" loading={save.isPending} onClick={create}>Ajouter</AppButton>
        </div>
      </div>
      {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      <button type="button" className="text-action" onClick={() => setOpen(false)}>Fermer</button>
    </div>
  );
}

function Group({ group, parishId, categories, onChange, onRemove }) {
  const setAmount = (index, amount) => onChange({ ...group, lines: group.lines.map((line, i) => (i === index ? { ...line, amount } : line)) });
  return (
    <section>
      <div className="section-head">
        <h2>{groupName(group)}</h2>
        <button type="button" className="text-action" aria-label={`Retirer : ${groupName(group)}`} onClick={onRemove}>Retirer</button>
      </div>
      <ul className="amount-lines">
        {group.lines.map((line, index) => {
          const category = categories.find((item) => item.code === line.categoryCode)?.label || 'Montant';
          return (
            <li key={`${line.categoryCode}-${index}`}>
              <label htmlFor={`amount-${group.key}-${index}`}>{category}</label>
              <AmountField id={`amount-${group.key}-${index}`} label={`${category}, ${groupName(group)}`} value={line.amount} onChange={(amount) => setAmount(index, amount)} />
              {group.lines.length > 1 ? (
                <button type="button" className="line-remove" aria-label={`Retirer la ligne ${category}`} onClick={() => onChange({ ...group, lines: group.lines.filter((_, i) => i !== index) })}>
                  <span aria-hidden="true">×</span>
                </button>
              ) : <span />}
            </li>
          );
        })}
      </ul>
      <AddCollection
        parishId={parishId}
        categories={categories}
        taken={group.lines.map((line) => line.categoryCode)}
        onAdd={(codes) => onChange({ ...group, lines: [...group.lines, ...codes.map((categoryCode) => ({ categoryCode, amount: '' }))] })}
      />
      {group.eventId ? null : (
        <div className="form-field">
          <label htmlFor={`place-${group.key}`}>Lieu</label>
          <AppInput id={`place-${group.key}`} maxLength={150} value={group.place} onChange={(event) => onChange({ ...group, place: event.target.value })} />
        </div>
      )}
    </section>
  );
}

function CollectionForm({ parishId, parishName, entry, categories, firstDay }) {
  const navigate = useNavigate();
  const { has } = usePermissions();
  const today = parishTodayIso();
  const [operationId] = useState(() => entry?.operationId || crypto.randomUUID());
  const [day, setDay] = useState(entry?.collectedOn || firstDay);
  const [title, setTitle] = useState(entry?.title || '');
  const [groups, setGroups] = useState(() => groupLines(entry?.lines || []));
  const [counted, setCounted] = useState(entry?.declaredTotal == null ? '' : String(entry.declaredTotal));
  const [problem, setProblem] = useState('');
  const save = useCollectionSave(parishId);

  const programme = useQuery({
    queryKey: ['liturgy', parishId, day, day],
    queryFn: () => liturgyRequest(parishId, `?from=${day}&to=${day}`),
    enabled: Boolean(day) && has(PERMISSIONS.SCHEDULE_READ),
  });
  const events = (programme.data?.events || []).filter((event) => event.status !== 'CANCELLED' && event.sourceState !== 'REMOVED' && event.startsAt.slice(0, 10) === day);
  const named = groups.map((group) => ({ ...group, title: group.title || events.find((event) => event.id === group.eventId)?.title || '' }));
  const total = totalOf(groups);
  const gap = total != null && counted !== '' ? Number(counted) - total : null;
  const usualTitle = `Quête du ${formatJour(day)}${groups.length === 1 && groups[0].time ? `, ${formatHeure(groups[0].time)}` : ''}`;

  const toggle = (event) => {
    setProblem('');
    setGroups((current) => (current.some((group) => group.eventId === event.id)
      ? current.filter((group) => group.eventId !== event.id)
      : [...current, newGroup(event, parishName, categories, day)].sort((a, b) => (a.time || '99').localeCompare(b.time || '99'))));
  };
  // Une messe appartient à son jour : changer de jour retire celles de l’ancien.
  const changeDay = (value) => {
    if (!value) return;
    setDay(value);
    setGroups((current) => current.filter((group) => !group.eventId));
  };

  const submit = (send) => {
    const missing = [
      [!groups.length, 'Choisissez au moins une messe, ou « Autre recette ».'],
      [groups.some((group) => !group.place.trim()), 'Écrivez le lieu.'],
      [send && total == null, 'Écrivez tous les montants. Mettez 0 s’il n’y a rien eu.'],
      [send && counted === '', 'Recomptez l’argent et écrivez le total trouvé.'],
      [send && gap, 'Les deux totaux sont différents. Recomptez, ou gardez en brouillon.'],
      [send && day > today, 'Cette date n’est pas encore passée.'],
    ].find(([test]) => test);
    setProblem(missing ? missing[1] : '');
    if (missing) return;
    const body = {
      operationId, collectedOn: day, title: title.trim() || usualTitle, declaredTotal: counted === '' ? null : Number(counted), version: entry?.version ?? 0, lines: toLines(groups),
    };
    save.mutate(async (request) => {
      let id = entry?.id;
      let version = body.version + 1;
      if (id) await request(`/${id}`, 'PUT', body);
      else { id = (await request('', 'POST', body)).id; version = 0; }
      if (send) await request(`/${id}/soumettre`, 'POST', { version, reason: 'Comptage terminé' });
      return id;
    }, {
      onSuccess: (id) => navigate(`/admin/quetes/${day.slice(0, 7)}/${id}`, {
        replace: true,
        state: { info: send ? 'Comptage envoyé. Une autre personne doit le contrôler.' : 'Comptage gardé en brouillon.' },
      }),
    });
  };

  return (
    <form className="collection-form" onSubmit={(event) => { event.preventDefault(); submit(true); }}>
      <div className="form-field">
        <label htmlFor="collection-day">Jour</label>
        <AppInput id="collection-day" type="date" max={today} value={day} onChange={(event) => changeDay(event.target.value)} />
      </div>
      <div>
        <h2>Quelle messe ?</h2>
        <div className="slot-choice" role="group" aria-label="Messes comptées">
          {events.map((event) => (
            <button key={event.id} type="button" aria-pressed={groups.some((group) => group.eventId === event.id)} onClick={() => toggle(event)}>
              {formatHeure(event.startsAt.slice(11, 16))}<small>{event.title}</small>
            </button>
          ))}
          <button type="button" className="slot-other" onClick={() => { setProblem(''); setGroups((current) => [...current, newGroup(null, parishName, categories, day, !events.length && !current.length)]); }}>{events.length ? 'Autre recette' : 'Compter ce jour'}</button>
        </div>
        {!programme.isLoading && !events.length ? <p className="muted">Aucune messe n’est inscrite ce jour-là.</p> : null}
        {programme.isLoading ? <p className="muted">Chargement des messes…</p> : null}
      </div>
      {named.map((group) => (
        <Group
          key={group.key}
          group={group}
          parishId={parishId}
          categories={categories}
          onChange={(next) => { setProblem(''); setGroups((current) => current.map((item) => (item.key === next.key ? next : item))); }}
          onRemove={() => setGroups((current) => current.filter((item) => item.key !== group.key))}
        />
      ))}
      {groups.length ? (
        <section className="collection-check">
          <div className="sum"><p>Total</p>{total == null ? <p className="muted">Écrivez les montants ci-dessus.</p> : <strong>{formatCurrency(total)}</strong>}</div>
          <div className="form-field">
            <label htmlFor="collection-counted">Recomptez tout l’argent : combien trouvez-vous ?</label>
            <AmountField id="collection-counted" value={counted} onChange={(value) => { setProblem(''); setCounted(value); }} />
            <small role="status" className={gap ? 'due' : ''}>
              {gap === null ? '' : gap === 0 ? 'Les deux totaux sont les mêmes.' : `Écart de ${formatCurrency(Math.abs(gap))} ${gap > 0 ? 'en trop' : 'en moins'}.`}
            </small>
          </div>
          <div className="form-field">
            <label htmlFor="collection-title">Nom du comptage <span className="optional">(facultatif)</span></label>
            <AppInput id="collection-title" maxLength={150} placeholder={usualTitle} value={title} onChange={(event) => setTitle(event.target.value)} />
          </div>
        </section>
      ) : null}
      {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row">
        <AppButton type="submit" loading={save.isPending}>Envoyer pour contrôle</AppButton>
        <AppButton variant="secondary" disabled={save.isPending} onClick={() => submit(false)}>Garder en brouillon</AppButton>
      </div>
    </form>
  );
}

export default function CollectionFormPage() {
  const { month: savedMonth, id } = useParams();
  const [params] = useSearchParams();
  const { activeParish } = useTenant();
  const today = parishTodayIso();
  const month = savedMonth || (isMonth(params.get('mois')) ? params.get('mois') : today.slice(0, 7));
  const { data, error } = useCollections(activeParish?.id, month);
  const entry = id ? data?.entries.find((item) => item.id === id) : null;
  const ready = data && (!id || entry);
  const locked = data?.closed || (entry && (entry.status !== 'DRAFT' || entry.reversalOf));

  return (
    <div className="stack">
      <PageHeader
        title={id ? 'Modifier le comptage' : 'Compter une quête'}
        backTo={id ? `/admin/quetes/${month}/${id}` : `/admin/quetes?mois=${month}`}
        backLabel={id ? 'Comptage' : 'Quêtes et recettes'}
      />
      {error ? <p className="alert-error" role="alert">{error.message}</p> : null}
      {locked ? <p role="status">{data.closed ? 'Ce mois est clôturé.' : 'Ce comptage ne peut plus être modifié.'}</p> : null}
      {!ready && !error ? <p className="muted">Chargement…</p> : null}
      {ready && !locked ? (
        <CollectionForm
          key={entry?.id || 'nouveau'}
          parishId={activeParish.id}
          parishName={activeParish.name}
          entry={entry}
          categories={data.categories}
          firstDay={month === today.slice(0, 7) ? today : lastDay(month)}
        />
      ) : null}
    </div>
  );
}
