import React, { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import '../../../components/life/life.css';
import AnswerMark from '../../../components/ui/AnswerMark';
import AppButton from '../../../components/ui/AppButton';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PERMISSIONS } from '../../../constants/roles';
import { useLife, useLifeSave } from '../../../hooks/queries/useParishLife';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { formatDate } from '../../../utils/formatDate';
import { GROUP_SECTIONS } from '../../../utils/pastoral';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { KIND_NAMES, nextProgramYear, plural, WHOLE_PARISH } from '../../../utils/programs';
import GroupDialog from './GroupDialog';
import GroupReport from './GroupReport';
import LinkDialog from './LinkDialog';
import YearDialog from './YearDialog';

const programPath = (program, year) => `/admin/groupes/programme/${program.groupId || WHOLE_PARISH}?annee=${year.id}`;

/** Où en est un programme, en deux lignes, et la seule chose à faire ensuite. */
function progress(program, canValidate) {
  const { status, activities, waiting, toCheck, returned } = program;
  if (status === 'VALIDATED') return { mark: 'ok', text: `Validé le ${formatDate(program.validatedAt)}`, detail: plural(activities, 'activité') };
  if (status === 'SUBMITTED') {
    const by = `Remis le ${formatDate(program.submittedAt)}${program.submittedBy ? ` par ${program.submittedBy}` : ''}`;
    const detail = [plural(activities, 'activité'), toCheck ? `${toCheck} à vérifier` : '', returned ? plural(returned, 'renvoyée au groupe', 'renvoyées au groupe') : ''].filter(Boolean).join(', ');
    return { mark: waiting && canValidate ? 'none' : 'wait', text: by, detail, due: Boolean(waiting) && canValidate, check: Boolean(waiting) && canValidate };
  }
  return { mark: 'wait', text: 'Pas encore remis', detail: activities ? plural(activities, 'activité notée', 'activités notées') : '', open: true };
}

function ProgramLine({ program, year, canEdit, canValidate, onRemind }) {
  const { mark, text, detail, due, check, open } = progress(program, canValidate);
  const own = !program.groupId;
  return (
    <li className="row-item program-line">
      <div><AnswerMark state={own && open ? 'ok' : mark} /><div><p>{program.name}</p><small>{own ? 'Fêtes et activités de tous' : [KIND_NAMES[program.kind], program.leader].filter(Boolean).join(', ')}</small></div></div>
      <div className="program-side"><span className={due ? 'due' : undefined}>{own && open ? plural(program.activities, 'activité') : text}</span>{detail && !(own && open) ? <small>{detail}</small> : null}</div>
      <div className="program-actions">
        {open && canEdit && !own ? <button type="button" className="text-action" aria-label={`Rappeler ${program.name}`} onClick={() => onRemind(program)}>Rappeler</button> : null}
        {check
          ? <Link className="btn btn-primary btn-sm" aria-label={`Vérifier le programme : ${program.name}`} to={programPath(program, year)}>Vérifier</Link>
          : <Link className="text-action" aria-label={`Ouvrir le programme : ${program.name}`} to={programPath(program, year)}>{open && canEdit ? 'Saisir' : 'Ouvrir'}</Link>}
      </div>
    </li>
  );
}

function Programs({ query, canEdit, canValidate, onRemind, onYear, onPickYear }) {
  const { data, error, isLoading, refetch } = query;
  if (error) return <LoadError onRetry={refetch}>Impossible d’afficher les programmes.</LoadError>;
  if (isLoading) return <p className="muted">Chargement…</p>;
  if (!data.year) {
    return (
      <section>
        <h2>Aucune année préparée</h2>
        <p>Choisissez l’année que couvrent les programmes. Chaque groupe pourra ensuite remettre le sien.</p>
        {canEdit ? <AppButton onClick={() => onYear(nextProgramYear(parishTodayIso()))}>Préparer une année</AppButton> : <p className="muted">Le curé, un vicaire ou le secrétariat la prépare.</p>}
      </section>
    );
  }
  const groups = data.programs.filter((program) => program.groupId);
  const given = groups.filter((program) => program.status !== 'OPEN').length;
  const order = (program) => (program.status === 'SUBMITTED' && program.waiting ? 0 : program.status === 'OPEN' ? 1 : 2);
  const sorted = [...groups].sort((a, b) => order(a) - order(b));
  const own = data.programs.filter((program) => !program.groupId);
  return (
    <>
      <p className="program-year">
        <span><strong>Année {data.year.name}{groups.length ? ` : ${plural(given, 'programme remis', 'programmes remis')} sur ${groups.length}` : ''}.</strong>{data.year.dueOn ? ` À remettre avant le ${formatDate(data.year.dueOn)}.` : ''}</span>
        {canEdit ? <button type="button" className="text-action" onClick={() => onYear(data.year)}>Changer les dates</button> : null}
      </p>
      {groups.length ? null : <p className="muted" role="status">Aucun groupe pour l’instant. Ajoutez-les dans « Groupes ».</p>}
      <ul className="rows">
        {[...sorted, ...own].map((program) => <ProgramLine key={program.groupId || WHOLE_PARISH} program={program} year={data.year} canEdit={canEdit} canValidate={canValidate} onRemind={onRemind} />)}
      </ul>
      {data.years.length > 1 || canEdit ? (
        <details className="more">
          <summary>Autres années</summary>
          <ul className="rows">
            {data.years.filter((year) => year.id !== data.year.id).map((year) => <li key={year.id} className="row-item"><div><p>{year.name}</p></div><button type="button" className="text-action" aria-label={`Voir l’année ${year.name}`} onClick={() => onPickYear(year.id)}>Voir</button></li>)}
          </ul>
          {canEdit ? <button type="button" className="text-action" onClick={() => onYear(nextProgramYear(data.years[0].endsOn))}>Préparer une autre année</button> : null}
        </details>
      ) : null}
    </>
  );
}

function GroupLine({ group, canEdit, onEdit }) {
  return (
    <li className="row-item">
      <div>
        <p><strong>{group.name}</strong></p>
        <small>{[KIND_NAMES[group.kind], group.leader ? `responsable : ${group.leader}` : ''].filter(Boolean).join(', ')}</small>
        {group.leader || !group.active ? null : <small className="due">Responsable à préciser</small>}
      </div>
      {canEdit ? <button type="button" className="text-action" aria-label={`Modifier ${group.name}`} onClick={() => onEdit(group)}>Modifier</button> : null}
    </li>
  );
}

function Groups({ query, canEdit, onEdit, canSeeChoirs }) {
  const { data, error, isLoading, refetch } = query;
  if (error) return <LoadError onRetry={refetch}>Impossible d’afficher les groupes.</LoadError>;
  if (isLoading) return <p className="muted">Chargement…</p>;
  if (!data.length) return <p className="muted" role="status">Aucun groupe pour l’instant.</p>;
  const former = data.filter((group) => !group.active);
  return (
    <>
      {GROUP_SECTIONS.map(([title, kinds]) => [title, data.filter((group) => group.active && kinds.includes(group.kind))]).filter(([, groups]) => groups.length).map(([title, groups]) => (
        <section key={title}>
          <div className="section-head"><h2>{title}</h2>{title === 'Chorales' && canSeeChoirs ? <Link className="text-action" to="/admin/chorales">Relier à Chorale Management</Link> : null}</div>
          <ul className="rows">{groups.map((group) => <GroupLine key={group.id} group={group} canEdit={canEdit} onEdit={onEdit} />)}</ul>
        </section>
      ))}
      <p><Link className="text-action" to="/admin/pastorale">Voir les membres et leurs responsabilités</Link></p>
      {former.length ? <details className="more"><summary>Anciens groupes ({former.length})</summary><ul className="rows">{former.map((group) => <GroupLine key={group.id} group={group} canEdit={canEdit} onEdit={onEdit} />)}</ul></details> : null}
    </>
  );
}

const TABS = [{ value: 'programmes', label: 'Programmes' }, { value: 'groupes', label: 'Groupes' }, { value: 'bilan', label: 'Bilan' }];

export default function GroupsPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const [params, setParams] = useSearchParams();
  const [dialog, setDialog] = useState(null);
  const [notice, setNotice] = useState('');
  const parishId = activeParish?.id;
  const tab = TABS.some(({ value }) => value === params.get('vue')) ? params.get('vue') : 'programmes';
  const yearId = params.get('annee');
  const canEdit = has(PERMISSIONS.PASTORAL_MANAGE);
  const programs = useLife(parishId, `/programmes${yearId ? `?annee=${yearId}` : ''}`);
  const groups = useLife(parishId, '/groupes', { enabled: Boolean(parishId) && tab === 'groupes' });
  const save = useLifeSave(parishId);
  const open = (kind, card = null) => { save.reset(); setNotice(''); setDialog({ kind, card }); };
  const go = (next) => { setNotice(''); setParams(next, { replace: true }); };

  return (
    <div className="stack">
      <PageHeader
        title="Groupes et chorales"
        subtitle="Leurs programmes de l’année, et ce qui a été fait"
        actions={canEdit && tab === 'groupes' ? <AppButton onClick={() => open('group')}>Ajouter un groupe</AppButton> : null}
      />
      <ViewTabs label="Rubrique" options={TABS} value={tab} onChange={(vue) => go({ vue })} />
      {notice ? <p className="alert-success" role="status">{notice}</p> : null}
      {tab === 'programmes' ? <Programs query={programs} canEdit={canEdit} canValidate={has(PERMISSIONS.PROGRAM_VALIDATE)} onRemind={(program) => open('link', program)} onYear={(year) => open('year', year)} onPickYear={(annee) => go({ vue: 'programmes', annee })} /> : null}
      {tab === 'groupes' ? <Groups query={groups} canEdit={canEdit} canSeeChoirs={has(PERMISSIONS.CHOIR_READ)} onEdit={(group) => open('group', group)} /> : null}
      {tab === 'bilan' ? <GroupReport parishId={parishId} year={programs.data?.year} canEdit={canEdit} /> : null}
      {dialog?.kind === 'group' ? <GroupDialog group={dialog.card} save={save} onClose={() => setDialog(null)} onSaved={(name) => { setDialog(null); setNotice(dialog.card ? `« ${name} » est à jour.` : `« ${name} » est ajouté.`); }} /> : null}
      {dialog?.kind === 'year' ? <YearDialog year={dialog.card} save={save} onClose={() => setDialog(null)} /> : null}
      {dialog?.kind === 'link' ? <LinkDialog program={dialog.card} year={programs.data.year} parish={activeParish.nom || activeParish.name} save={save} onClose={() => setDialog(null)} /> : null}
    </div>
  );
}
