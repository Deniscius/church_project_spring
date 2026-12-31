import React, { useState } from 'react';
import { useParams, useSearchParams } from 'react-router-dom';
import '../../../components/life/life.css';
import ActivityForm from '../../../components/life/ActivityForm';
import FileImport from '../../../components/life/FileImport';
import AnswerMark from '../../../components/ui/AnswerMark';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { useLife, useLifeSave } from '../../../hooks/queries/useParishLife';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { lifeRequest } from '../../../services/parishLife.service';
import { formatDate } from '../../../utils/formatDate';
import { asInput, conflictText, lineText, placeText, plural, sortLines, WHOLE_PARISH } from '../../../utils/programs';
import LinkDialog from './LinkDialog';

const SHOWN = 5;

function Lines({ lines, mark, children }) {
  const [first, rest] = lines.length > SHOWN + 1 ? [lines.slice(0, SHOWN), lines.slice(SHOWN)] : [lines, []];
  const row = (line) => (
    <li key={line.id} className="row-item program-line">
      <div>{mark ? <AnswerMark state={mark} /> : null}<div><p>{line.title}</p><small>{lineText(line)}</small>{line.note ? <small className="note-left">{`«\u00a0${line.note}\u00a0»`}</small> : null}</div></div>
      {children(line)}
    </li>
  );
  return (
    <>
      <ul className="rows">{first.map(row)}</ul>
      {rest.length ? <details className="more"><summary>Voir les {rest.length} autres</summary><ul className="rows">{rest.map(row)}</ul></details> : null}
    </>
  );
}

export default function GroupProgramPage() {
  const { groupId } = useParams();
  const [params] = useSearchParams();
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const [dialog, setDialog] = useState(null);
  const [word, setWord] = useState('');
  const [notice, setNotice] = useState('');
  const parishId = activeParish?.id;
  const base = `/programmes/${groupId}`;
  const asked = params.get('annee');
  const { data, error, isLoading, refetch } = useLife(parishId, `${base}${asked ? `?annee=${asked}` : ''}`);
  const save = useLifeSave(parishId);
  const canEdit = has(PERMISSIONS.PASTORAL_MANAGE);
  const canValidate = has(PERMISSIONS.PROGRAM_VALIDATE);
  const year = data?.year;
  const own = groupId === WHOLE_PARISH;
  const path = (rest) => `${base}${rest}?annee=${year.id}`;
  const open = (next) => { save.reset(); setNotice(''); setWord(''); setDialog(next); };
  const act = (request, text) => save.mutate(request, { onSuccess: () => { setDialog(null); setNotice(text); } });
  const validate = (lines, keep, text) => act([path('/validation'), 'POST', { lines: lines.map(({ id, version }) => ({ id, version })), keep }], text);
  const { conflicts, ready, returned, undated, confirmed } = sortLines(data?.lines || []);
  // Une secrétaire prépare ; ce qui est validé ne change qu’avec le curé ou un vicaire.
  const mayChange = (line) => canEdit && (line.state === 'DRAFT' || canValidate);
  const actions = (line) => (mayChange(line) ? <button type="button" className="text-action" aria-label={`Changer ${line.title}`} onClick={() => open({ kind: 'line', line })}>Changer</button> : null);
  const status = !data ? '' : data.status === 'VALIDATED' ? `validé le ${formatDate(data.validatedAt)}`
    : data.status === 'SUBMITTED' ? `remis le ${formatDate(data.submittedAt)}${data.submittedBy ? ` par ${data.submittedBy}` : ''}` : own ? '' : 'pas encore remis';

  return (
    <div className="stack">
      <PageHeader
        title={data?.name || 'Programme'}
        subtitle={year ? [`Programme ${year.name}`, status].filter(Boolean).join(', ') : ' '}
        backTo="/admin/groupes"
        backLabel="Programmes"
        actions={canEdit && year ? <AppButton variant={ready.length && canValidate ? 'secondary' : 'primary'} onClick={() => open({ kind: 'line', line: null })}>Ajouter une activité</AppButton> : null}
      />
      {error ? <LoadError onRetry={refetch}>{error.status === 404 || error.status === 400 ? error.message : 'Impossible d’afficher ce programme.'}</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {notice ? <p className="alert-success" role="status">{notice}</p> : null}
      {save.error && !dialog ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      {data && canEdit && !own ? <div className="button-row"><button type="button" className="text-action" onClick={() => open({ kind: 'link' })}>Donner le lien au responsable</button>{dialog?.kind === 'file' ? null : <button type="button" className="text-action" onClick={() => open({ kind: 'file' })}>Lire un fichier Word ou Excel</button>}</div> : null}
      {dialog?.kind === 'file' ? (
        <FileImport
          year={year}
          places={data.places}
          read={(body) => lifeRequest(parishId, `/programmes/fichier?annee=${year.id}`, 'POST', body)}
          add={(lines) => save.mutateAsync([path('/lignes'), 'POST', { lines }])}
          onDone={(count) => { setDialog(null); setNotice(`${plural(count, 'activité ajoutée', 'activités ajoutées')} au programme.`); }}
          onCancel={() => setDialog(null)}
        />
      ) : null}
      {data && !data.lines.length ? <p className="muted" role="status">Rien dans ce programme pour l’instant.</p> : null}

      {conflicts.length ? (
        <section>
          <h2>À vérifier</h2>
          {conflicts.map((line) => (
            <div key={line.id} className="clash">
              <AnswerMark state="none" />
              <div>
                <p>{line.title}</p>
                <small>{lineText(line)}</small>
                <small className="due">{conflictText(line.conflict)}</small>
                <div className="button-row">
                  {canEdit && line.conflict.freePlace ? <button type="button" className="btn btn-secondary btn-sm" disabled={save.isPending} onClick={() => act([path(`/lignes/${line.id}`), 'PUT', asInput(line, { place: line.conflict.freePlace })], `« ${line.title} » passe à un autre lieu : ${placeText(line.conflict.freePlace)}.`)}>Lieu libre : {placeText(line.conflict.freePlace)}</button> : null}
                  {canValidate && !own ? <button type="button" className="btn btn-secondary btn-sm" onClick={() => open({ kind: 'return', line })}>Renvoyer avec un mot</button> : null}
                  {canValidate ? <button type="button" className="text-action" disabled={save.isPending} onClick={() => validate([line], true, `« ${line.title} » est gardée et validée.`)}>Garder quand même</button> : null}
                  {actions(line)}
                </div>
              </div>
            </div>
          ))}
        </section>
      ) : null}

      {ready.length ? (
        <section>
          <h2>{canValidate ? 'Sans problème' : 'En attente de validation'}</h2>
          <Lines lines={ready} mark={canValidate ? 'ok' : 'wait'}>
            {(line) => <div className="program-actions">{actions(line)}</div>}
          </Lines>
          {canValidate ? <div className="button-row"><AppButton loading={save.isPending} onClick={() => validate(ready, false, `${plural(ready.length, 'activité validée', 'activités validées')}, dans l’agenda.`)}>{ready.length > 1 ? `Valider les ${ready.length}${conflicts.length ? ' sans problème' : ' activités'}` : 'Valider cette activité'}</AppButton></div> : null}
        </section>
      ) : null}

      {data && canEdit && !own && data.status === 'OPEN' && data.lines.length && !canValidate ? <div className="button-row"><AppButton loading={save.isPending} onClick={() => act([path('/remise'), 'POST'], 'Programme remis : le curé ou un vicaire peut le valider.')}>Remettre pour validation</AppButton></div> : null}
      {returned.length ? <section><h2>Renvoyées au groupe</h2><Lines lines={returned} mark="wait">{(line) => <div className="program-actions">{actions(line)}</div>}</Lines></section> : null}
      {undated.length ? <section><h2>Date à fixer</h2><Lines lines={undated}>{(line) => <div className="program-actions">{actions(line)}</div>}</Lines></section> : null}
      {confirmed.length ? <section><h2>Dans l’agenda</h2><Lines lines={confirmed} mark="ok">{(line) => <div className="program-actions">{actions(line)}</div>}</Lines></section> : null}

      {dialog?.kind === 'line' ? (
        <ActivityForm
          line={dialog.line}
          year={year}
          places={data.places}
          title={dialog.line ? 'Changer l’activité' : 'Ajouter une activité'}
          confirmLabel={dialog.line ? 'Enregistrer' : 'Ajouter au programme'}
          busy={save.isPending}
          error={save.error}
          onClose={() => setDialog(null)}
          before={dialog.line ? (
            <div className="button-row">
              {canValidate && !own && dialog.line.state === 'DRAFT' ? <button type="button" className="text-action" onClick={() => open({ kind: 'return', line: dialog.line })}>Renvoyer avec un mot</button> : null}
              <button type="button" className="text-action danger" onClick={() => open({ kind: 'remove', line: dialog.line })}>Retirer du programme</button>
            </div>
          ) : null}
          onSubmit={(values) => act(dialog.line
            ? [path(`/lignes/${dialog.line.id}`), 'PUT', asInput(values)]
            : [path('/lignes'), 'POST', { lines: [asInput(values)] }], dialog.line ? `« ${values.title} » est à jour.` : `« ${values.title} » est ajoutée.`)}
        />
      ) : null}
      {dialog?.kind === 'remove' ? (
        <AppDialog open danger title={`Retirer « ${dialog.line.title} » ?`} confirmLabel="Oui, retirer" cancelLabel="Garder" busy={save.isPending} onCancel={() => setDialog(null)} onConfirm={() => act([path(`/lignes/${dialog.line.id}`), 'DELETE'], `« ${dialog.line.title} » est retirée.`)}>
          <p>{dialog.line.state === 'CONFIRMED' ? 'Toutes ses dates disparaissent de l’agenda. Pour une seule date, utilisez plutôt l’agenda.' : 'Elle disparaît du programme.'}</p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
      {dialog?.kind === 'return' ? (
        <AppDialog
          open
          title={`Renvoyer « ${dialog.line.title} »`}
          confirmLabel="Renvoyer"
          busy={save.isPending}
          promptLabel="Que doit changer le groupe ?"
          promptPlaceholder="Ex. La salle est prise ce jour-là. Choisissez une autre date."
          promptValue={word}
          onPromptChange={setWord}
          onCancel={() => setDialog(null)}
          onConfirm={() => (word.trim() ? act([path(`/lignes/${dialog.line.id}/renvoi`), 'POST', { version: dialog.line.version, note: word.trim().slice(0, 300) }], `« ${dialog.line.title} » est renvoyée. Le responsable verra votre mot avec son lien.`) : document.querySelector('.dialog-body textarea')?.focus())}
        >
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
      {dialog?.kind === 'link' ? <LinkDialog program={{ ...data, groupId }} year={year} parish={activeParish.nom || activeParish.name} save={save} onClose={() => setDialog(null)} /> : null}
    </div>
  );
}
