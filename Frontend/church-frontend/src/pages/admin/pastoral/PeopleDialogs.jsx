import React from 'react';
import AppInput from '../../../components/ui/AppInput';
import EmailInput from '../../../components/ui/EmailInput';
import CheckLine from '../../../components/ui/CheckLine';
import ViewTabs from '../../../components/ui/ViewTabs';
import { GROUP_KINDS, PERSON_KINDS, sameName, USUAL_DUTIES, USUAL_NAMES, usualYear } from '../../../utils/pastoral';
import { emailError } from '../../../utils/email';
import CardDialog from './CardDialog';

const named = (values) => (values.name.trim() ? '' : 'Écrivez le nom.');
const twinIn = (cards) => (values, id) => (cards.some((card) => card.id !== id && sameName(card.values.name, values.name))
  ? `« ${values.name.trim()} » existe déjà. Enregistrez seulement s’il s’agit bien d’un autre.` : '');

export function PersonForm({ data, card, imported, save, onClose }) {
  return (
    <CardDialog
      kind="PERSON"
      card={card}
      imported={imported}
      start={{ name: '', kind: 'PERSON', email: null, phone: null }}
      title={card?.id ? card.values.name : 'Ajouter une personne'}
      check={(values) => named(values) || emailError(values.email) || ''}
      twin={twinIn(data.people)}
      prepare={(values) => ({ ...values, email: values.email?.trim() || null, phone: values.phone?.trim() || null, updateContacts: data.contactsVisible })}
      save={save}
      onClose={onClose}
    >
      {(values, change, known) => (
        <>
          {known ? null : <ViewTabs label="C’est" options={Object.entries(PERSON_KINDS).map(([value, label]) => ({ value, label }))} value={values.kind} onChange={(kind) => change({ kind })} />}
          <div className="form-field"><label htmlFor="person-name">Nom</label><AppInput id="person-name" maxLength={150} value={values.name} onChange={(event) => change({ name: event.target.value })} /></div>
          {data.contactsVisible ? (
            <div className="field-pair">
              <div className="form-field"><label htmlFor="person-phone">Téléphone <span className="optional">(facultatif)</span></label><AppInput id="person-phone" type="tel" maxLength={40} value={values.phone || ''} onChange={(event) => change({ phone: event.target.value })} /></div>
              <EmailInput id="person-email" optional autoComplete="off" value={values.email || ''} onChange={(email) => change({ email })} />
            </div>
          ) : null}
        </>
      )}
    </CardDialog>
  );
}

export function GroupForm({ data, card, imported, save, onClose }) {
  const taken = new Set(data.structures.filter((group) => group.id !== card?.id).map((group) => group.values.choirId));
  const choirs = data.choirs.filter((choir) => !taken.has(choir.id));
  return (
    <CardDialog
      kind="STRUCTURE"
      card={card}
      imported={imported}
      start={{ name: '', kind: 'COMMISSION', choirId: null, active: true }}
      title={card?.id ? 'Modifier le groupe' : 'Ajouter un groupe'}
      check={named}
      twin={twinIn(data.structures)}
      prepare={(values) => ({ ...values, choirId: values.kind === 'CHOIR' ? values.choirId : null })}
      save={save}
      onClose={onClose}
    >
      {(values, change, known) => (
        <>
          <div className="form-field">
            <label htmlFor="group-kind">Type de groupe</label>
            <select id="group-kind" className="select" value={values.kind} onChange={(event) => change({ kind: event.target.value, ...(!values.name.trim() || Object.values(USUAL_NAMES).includes(values.name) ? { name: USUAL_NAMES[event.target.value] || '' } : {}) })}>
              {Object.entries(GROUP_KINDS).filter(([value]) => value !== 'PRAYER_GROUP' || values.kind === value).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
            </select>
          </div>
          {values.kind === 'CHOIR' && choirs.length ? (
            <div className="form-field">
              <label htmlFor="group-choir">Chorale de la paroisse</label>
              <select id="group-choir" className="select" value={values.choirId || ''} onChange={(event) => change({ choirId: event.target.value || null, name: choirs.find((choir) => choir.id === event.target.value)?.name || '' })}>
                <option value="">Une autre chorale</option>
                {choirs.map((choir) => <option key={choir.id} value={choir.id}>{choir.name}</option>)}
              </select>
            </div>
          ) : null}
          {values.kind === 'CHOIR' && values.choirId ? null : <div className="form-field"><label htmlFor="group-name">Nom</label><AppInput id="group-name" maxLength={150} value={values.name} onChange={(event) => change({ name: event.target.value })} /></div>}
          {known ? <CheckLine label="Groupe en activité" hint="Sinon il est rangé avec les anciens groupes." checked={values.active} onChange={(active) => change({ active })} /> : null}
        </>
      )}
    </CardDialog>
  );
}

export function MandateForm({ data, card, structureId, today, save, onClose }) {
  const check = (values) => [
    [!values.participantId, 'Choisissez la personne.'],
    [!values.responsibility.trim(), 'Écrivez sa fonction.'],
    [!values.startsOn, 'Indiquez depuis quand.'],
    [values.endsOn && values.endsOn < values.startsOn, 'La fin doit venir après le début.'],
  ].find(([test]) => test)?.[1];
  return (
    <CardDialog kind="MANDATE" card={card} start={{ participantId: '', structureId, responsibility: 'Membre', startsOn: today, endsOn: null }} title={card ? 'Modifier la fonction' : 'Ajouter un membre'} check={check} save={save} onClose={onClose}>
      {(values, change) => (
        <>
          <div className="form-field">
            <label htmlFor="mandate-person">Personne</label>
            <select id="mandate-person" className="select" value={values.participantId} onChange={(event) => change({ participantId: event.target.value })}>
              <option value="">Choisir</option>
              {data.people.map((person) => <option key={person.id} value={person.id}>{person.values.name}</option>)}
            </select>
            <small>Absente de la liste ? Ajoutez-la d’abord dans « Personnes ».</small>
          </div>
          <div className="form-field"><label htmlFor="mandate-role">Fonction</label><AppInput id="mandate-role" maxLength={150} list="mandate-duties" value={values.responsibility} onChange={(event) => change({ responsibility: event.target.value })} /><datalist id="mandate-duties">{USUAL_DUTIES.map((duty) => <option key={duty} value={duty} />)}</datalist></div>
          <div className="field-pair">
            <div className="form-field"><label htmlFor="mandate-start">Depuis le</label><AppInput id="mandate-start" type="date" value={values.startsOn} onChange={(event) => change({ startsOn: event.target.value })} /></div>
            <div className="form-field"><label htmlFor="mandate-end">Jusqu’au <span className="optional">(facultatif)</span></label><AppInput id="mandate-end" type="date" min={values.startsOn} value={values.endsOn || ''} onChange={(event) => change({ endsOn: event.target.value || null })} /></div>
          </div>
        </>
      )}
    </CardDialog>
  );
}

export function YearForm({ card, today, save, onClose }) {
  const check = (values) => named(values) || (!values.startsOn || !values.endsOn ? 'Indiquez le début et la fin.' : values.endsOn < values.startsOn ? 'La fin doit venir après le début.' : '');
  return (
    <CardDialog kind="YEAR" card={card} start={usualYear(today)} title={card ? 'Modifier l’année pastorale' : 'Ajouter une année pastorale'} check={check} save={save} onClose={onClose}>
      {(values, change) => (
        <>
          <div className="form-field"><label htmlFor="year-name">Nom</label><AppInput id="year-name" maxLength={150} value={values.name} onChange={(event) => change({ name: event.target.value })} /></div>
          <div className="field-pair">
            <div className="form-field"><label htmlFor="year-start">Du</label><AppInput id="year-start" type="date" value={values.startsOn} onChange={(event) => change({ startsOn: event.target.value })} /></div>
            <div className="form-field"><label htmlFor="year-end">Au</label><AppInput id="year-end" type="date" min={values.startsOn} value={values.endsOn} onChange={(event) => change({ endsOn: event.target.value })} /></div>
          </div>
        </>
      )}
    </CardDialog>
  );
}
