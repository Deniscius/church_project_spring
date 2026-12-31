import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import AnswerMark from '../../../components/ui/AnswerMark';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import LoadError from '../../../components/ui/LoadError';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PERMISSIONS } from '../../../constants/roles';
import { useCatechism, useCatechismSave } from '../../../hooks/queries/useCatechism';
import { usePermissions } from '../../../hooks/usePermissions';
import { fullName, SACRAMENT_NAMES, SACRAMENTS, yearName } from '../../../utils/catechism';
import { formatDate, majuscule } from '../../../utils/formatDate';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { plural } from '../../../utils/programs';

const SHOWN = 8;

function People({ title, mark, people, side, first = '' }) {
  if (!people.length) return null;
  const line = (person) => (
    <li key={person.id} className="row-item sacrament-line">
      <div><AnswerMark state={mark} /><div><p><strong><Link to={`/admin/catechese/personne/${person.id}`}>{fullName(person)}</Link></strong></p><small className={person.toCheck.length ? 'due' : undefined}>{person.toCheck.length ? majuscule(person.toCheck.join(', ').toLocaleLowerCase('fr')) : person.receivedOn ? `Reçu le ${formatDate(person.receivedOn)}` : person.group}</small></div></div>
      {side?.(person)}
    </li>
  );
  return (
    <section>
      <h2>{title} : {people.length}</h2>
      {first}
      <ul className="rows">{people.slice(0, SHOWN).map(line)}</ul>
      {people.length > SHOWN ? <details className="more"><summary>Voir les {people.length - SHOWN} autres</summary><ul className="rows">{people.slice(SHOWN).map(line)}</ul></details> : null}
    </section>
  );
}

/** Le secrétariat prépare la liste ; seul le curé admet. */
export default function Sacraments({ parishId, year }) {
  const { has } = usePermissions();
  const [kind, setKind] = useState('COMMUNION');
  const [dialog, setDialog] = useState(null);
  const [date, setDate] = useState(parishTodayIso());
  const [notice, setNotice] = useState('');
  const { data, error, isLoading, refetch } = useCatechism(parishId, `/sacrements/${kind}?annee=${year}`);
  const save = useCatechismSave(parishId);
  const canAdmit = has(PERMISSIONS.CATECHISM_ADMIT);
  const by = (state) => (data?.people || []).filter((person) => person.state === state);
  const [toCheck, ready, admitted, received] = ['CHECK', 'READY', 'ADMITTED', 'RECEIVED'].map(by);
  const name = SACRAMENT_NAMES[kind];
  const open = (next) => { save.reset(); setNotice(''); setDialog(next); };
  const send = (path, body, text) => save.mutate([path, 'POST', { kind, ...body }], { onSuccess: () => { setDialog(null); setNotice(text); } });
  const admit = (people, keep) => send('/admissions', { year, people: people.map(({ id }) => id), keep }, `${plural(people.length, 'personne admise', 'personnes admises')}.`);

  return (
    <>
      <div className="no-print"><ViewTabs label="Sacrement" options={SACRAMENTS.map(([value, label]) => ({ value, label }))} value={kind} onChange={(next) => { setNotice(''); setKind(next); }} /></div>
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher la liste.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {notice ? <p className="alert-success" role="status">{notice}</p> : null}
      {save.error && !dialog ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      {data && !data.people.length ? <p className="muted" role="status">Personne en dernière année pour ce sacrement en {yearName(year)}.</p> : null}
      <People title="À vérifier" mark="no" people={toCheck} side={(person) => (canAdmit ? <button type="button" className="text-action" aria-label={`Admettre quand même ${fullName(person)}`} onClick={() => open({ type: 'admettre', person })}>Admettre quand même</button> : null)} />
      <People title="Prêts" mark="ok" people={ready} />
      {ready.length ? (
        canAdmit ? <div className="button-row"><AppButton loading={save.isPending && !dialog} onClick={() => open({ type: 'tous' })}>{ready.length > 1 ? `Admettre les ${ready.length} prêts` : 'Admettre cette personne'}</AppButton></div>
          : <p className="muted">Le curé admet ces personnes depuis son compte.</p>
      ) : null}
      <People title="Admis" mark="ok" people={admitted} side={(person) => (canAdmit ? <button type="button" className="text-action" aria-label={`Retirer l’admission de ${fullName(person)}`} disabled={save.isPending} onClick={() => send('/admissions/retrait', { person: person.id }, `L’admission de ${fullName(person)} est retirée.`)}>Retirer</button> : null)} />
      {admitted.length ? <div className="button-row no-print"><AppButton variant={ready.length && canAdmit ? 'secondary' : 'primary'} onClick={() => open({ type: 'recu' })}>Noter le jour de la célébration</AppButton><button type="button" className="text-action" onClick={() => window.print()}>Imprimer la liste</button></div> : null}
      <People title="Ont reçu ce sacrement" mark="ok" people={received} />

      {dialog?.type === 'tous' ? (
        <AppDialog open title={`${name} : admettre ${ready.length > 1 ? `ces ${ready.length} personnes` : fullName(ready[0])} ?`} confirmLabel="Admettre" busy={save.isPending} onCancel={() => setDialog(null)} onConfirm={() => admit(ready, false)}>
          <p>Leur fiche est complète et leur dernière année est en cours.</p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
      {dialog?.type === 'admettre' ? (
        <AppDialog open title={`Admettre ${fullName(dialog.person)} ?`} confirmLabel="Admettre quand même" busy={save.isPending} onCancel={() => setDialog(null)} onConfirm={() => admit([dialog.person], true)}>
          <p>Point à vérifier : {dialog.person.toCheck.join(', ').toLocaleLowerCase('fr')}. Votre nom sera gardé avec cette décision.</p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
      {dialog?.type === 'recu' ? (
        <AppDialog open title={`${name} : la célébration a eu lieu`} confirmLabel={`Noter pour ${admitted.length > 1 ? `les ${admitted.length} admis` : fullName(admitted[0])}`} busy={save.isPending} onCancel={() => setDialog(null)} onConfirm={() => send('/celebrations', { people: admitted.map(({ id }) => id), receivedOn: date }, 'La date est notée sur chaque fiche.')}>
          <div className="dialog-form">
            <div className="form-field"><label htmlFor="received-on">Date</label><AppInput id="received-on" type="date" max={parishTodayIso()} value={date} onChange={(event) => setDate(event.target.value)} /></div>
            <p className="muted">Si quelqu’un était absent, retirez d’abord son admission.</p>
            {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
          </div>
        </AppDialog>
      ) : null}
    </>
  );
}
