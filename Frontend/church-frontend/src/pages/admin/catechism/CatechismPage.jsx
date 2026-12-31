import React, { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import '../../../components/catechism/catechism.css';
import CatechismGroupDialog from '../../../components/catechism/CatechismGroupDialog';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import ViewTabs from '../../../components/ui/ViewTabs';
import { useCatechism, useCatechismSave } from '../../../hooks/queries/useCatechism';
import { useTenant } from '../../../hooks/useTenant';
import { absenceText, fullName, meetingText, PATHS, WORRYING, yearName } from '../../../utils/catechism';
import { plural } from '../../../utils/programs';
import Sacraments from './Sacraments';
import Teachers from './Teachers';

const TABS = [{ value: 'groupes', label: 'Groupes' }, { value: 'inscrits', label: 'Inscrits' }, { value: 'catechistes', label: 'Catéchistes' }, { value: 'sacrements', label: 'Sacrements' }];

export function PersonLink({ person, detail }) {
  const absent = absenceText(person);
  return (
    <li>
      <Link className="row-link" to={`/admin/catechese/personne/${person.id}`}>
        <span><strong>{fullName(person)}</strong>{detail ? <small>{detail}</small> : null}{person.incomplete ? <small className="due">Fiche à compléter</small> : null}</span>
        {absent ? <span className={`row-side${person.absentInRow >= WORRYING ? ' due' : ''}`}>{absent}</span> : null}
        <Chevron />
      </Link>
    </li>
  );
}

function Groups({ data }) {
  if (!data.groups.length) return <p className="muted" role="status">Aucun groupe pour {yearName(data.year)}. Commencez par en ajouter un, puis inscrivez les personnes.</p>;
  return (
    <>
      <p><strong>{plural(data.people, 'inscrit')}, {plural(data.groups.length, 'groupe')}.</strong></p>
      {PATHS.map(([path, title]) => [title, data.groups.filter((group) => group.path === path)]).filter(([, groups]) => groups.length).map(([title, groups]) => (
        <section key={title}>
          <h2>{title}</h2>
          <ul className="rows">
            {groups.map((group) => (
              <li key={group.id}>
                <Link className="row-link group-line" to={`/admin/catechese/groupe/${group.id}`}>
                  <span><strong>{group.name}</strong><small>{meetingText(group)}, {plural(group.people, 'inscrit')}</small></span>
                  <span className={`row-side${group.teachers.length ? '' : ' due'}`}>{group.teachers.map(({ name }) => name).join(', ') || 'Catéchiste à trouver'}</span>
                  <Chevron />
                </Link>
              </li>
            ))}
          </ul>
        </section>
      ))}
    </>
  );
}

function People({ parishId, year }) {
  const [text, setText] = useState('');
  const [sought, setSought] = useState('');
  const { data, error, isLoading, refetch } = useCatechism(parishId, sought ? `/personnes?nom=${encodeURIComponent(sought)}` : `/personnes?annee=${year}`);
  return (
    <>
      <form className="find" role="search" onSubmit={(event) => { event.preventDefault(); setSought(text.trim().length > 1 ? text.trim() : ''); }}>
        <label htmlFor="kt-find">Retrouver une personne</label>
        <div><AppInput id="kt-find" type="search" autoComplete="off" placeholder="Nom ou prénom" value={text} onChange={(event) => { setText(event.target.value); if (!event.target.value) setSought(''); }} /><AppButton type="submit" variant="secondary">Chercher</AppButton></div>
        <small>Les anciennes années sont aussi cherchées.</small>
      </form>
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les inscrits.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !data.length ? <p className="muted" role="status">{sought ? 'Personne à ce nom.' : 'Aucun inscrit cette année pour l’instant.'}</p> : null}
      {data?.length ? <ul className="rows">{data.map((person) => <PersonLink key={person.id} person={person} detail={person.group} />)}</ul> : null}
    </>
  );
}

function SettingsDialog({ data, save, onClose }) {
  const [values, setValues] = useState({ ...data.settings, startsOn: data.startsOn, endsOn: data.endsOn });
  const length = (name, label) => (
    <div className="form-field"><label htmlFor={`kt-${name}`}>{label}</label><select id={`kt-${name}`} className="select" value={values[name]} onChange={(event) => setValues({ ...values, [name]: Number(event.target.value) })}>{[1, 2, 3, 4, 5, 6].map((count) => <option key={count} value={count}>{plural(count, 'an')}</option>)}</select></div>
  );
  const date = (name, label) => <div className="form-field"><label htmlFor={`kt-${name}`}>{label}</label><AppInput id={`kt-${name}`} type="date" value={values[name]} onChange={(event) => setValues({ ...values, [name]: event.target.value })} /></div>;
  return (
    <AppDialog open title="Durées et dates" confirmLabel="Enregistrer" busy={save.isPending} onCancel={onClose} onConfirm={() => save.mutate([`/reglages?annee=${data.year}`, 'PUT', values], { onSuccess: onClose })}>
      <div className="dialog-form">
        {length('communionYears', 'Avant la première communion')}
        {length('confirmationYears', 'Avant la confirmation')}
        {length('adultYears', 'Catéchumènes adultes')}
        {date('startsOn', `Première rencontre de ${yearName(data.year)}`)}
        {date('endsOn', 'Dernière rencontre')}
        {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}

export default function CatechismPage() {
  const { activeParish } = useTenant();
  const [params, setParams] = useSearchParams();
  const [dialog, setDialog] = useState(null);
  const parishId = activeParish?.id;
  const tab = TABS.some(({ value }) => value === params.get('vue')) ? params.get('vue') : 'groupes';
  const asked = /^\d{4}$/.test(params.get('annee') || '') ? params.get('annee') : '';
  const { data, error, isLoading, refetch } = useCatechism(parishId, asked ? `?annee=${asked}` : '');
  const teachers = useCatechism(parishId, '/catechistes', { enabled: Boolean(parishId) && dialog === 'groupe' });
  const save = useCatechismSave(parishId);
  const go = (next) => setParams({ ...(asked ? { annee: asked } : {}), ...next }, { replace: true });
  const open = (next) => { save.reset(); setDialog(next); };
  const action = !data ? null
    : tab === 'groupes' && !data.groups.length ? <AppButton onClick={() => open('groupe')}>Ajouter un groupe</AppButton>
      : tab === 'groupes' || tab === 'inscrits' ? (data.groups.length ? <Link className="btn btn-primary" to={`/admin/catechese/inscrire${asked ? `?annee=${asked}` : ''}`}>Inscrire une personne</Link> : null)
        : tab === 'catechistes' ? <AppButton onClick={() => setDialog('catechiste')}>Ajouter un catéchiste</AppButton> : null;

  return (
    <div className="stack">
      <PageHeader title="Catéchèse" subtitle={data ? `Année ${yearName(data.year)}` : ' '} actions={action} />
      <ViewTabs label="Rubrique" options={TABS} value={tab} onChange={(vue) => go({ vue })} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher la catéchèse.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && tab === 'groupes' ? (
        <>
          <Groups data={data} />
          <details className="more">
            <summary>Autres actions</summary>
            <div className="button-row">
              {data.groups.length ? <button type="button" className="text-action" onClick={() => open('groupe')}>Ajouter un groupe</button> : null}
              <button type="button" className="text-action" onClick={() => open('reglages')}>Changer les durées et les dates</button>
              {data.groups.length && data.year <= Math.max(...data.years) ? <Link className="text-action" to={`/admin/catechese/annee-suivante?annee=${data.year}`}>Préparer l’année {yearName(data.year + 1)}</Link> : null}
              {data.years.filter((year) => year !== data.year).map((year) => <button key={year} type="button" className="text-action" onClick={() => setParams({ annee: String(year) }, { replace: true })}>Voir {yearName(year)}</button>)}
            </div>
          </details>
        </>
      ) : null}
      {data && tab === 'inscrits' ? <People parishId={parishId} year={data.year} /> : null}
      {tab === 'catechistes' ? <Teachers parishId={parishId} adding={dialog === 'catechiste'} onAdded={() => setDialog(null)} /> : null}
      {data && tab === 'sacrements' ? <Sacraments parishId={parishId} year={data.year} /> : null}
      {dialog === 'groupe' && teachers.data ? <CatechismGroupDialog year={data.year} settings={data.settings} places={data.places} teachers={teachers.data.filter(({ active }) => active)} save={save} onClose={() => setDialog(null)} onSaved={() => setDialog(null)} /> : null}
      {dialog === 'groupe' && teachers.error ? <LoadError onRetry={teachers.refetch}>Impossible d’ouvrir ce formulaire.</LoadError> : null}
      {dialog === 'reglages' ? <SettingsDialog data={data} save={save} onClose={() => setDialog(null)} /> : null}
    </div>
  );
}
