import React, { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { asInput, lineText, plural } from '../../utils/programs';
import AppButton from '../ui/AppButton';
import ActivityForm from './ActivityForm';
import './life.css';

const LIMIT = 2_000_000;
const text = (line) => (line.title.length ? line.title : 'Sans nom');

/**
 * Lit le programme d’un groupe dans un fichier Word ou Excel : la personne relit, corrige, puis ajoute.
 * read(formData) lit le fichier ; add(lignes) enregistre celles qui restent cochées.
 */
export default function FileImport({ year, places, read, add, onDone, onCancel }) {
  const [lines, setLines] = useState(null);
  const [edited, setEdited] = useState(null);
  const [problem, setProblem] = useState('');
  const reading = useMutation({ mutationFn: read, onSuccess: (found) => setLines(found.map((line, index) => ({ ...line, durationMinutes: line.durationMinutes || 60, key: index, kept: true }))) });
  const adding = useMutation({ mutationFn: add, onSuccess: (_, sent) => onDone(sent.length) });
  const kept = (lines || []).filter((line) => line.kept);
  const update = (key, change) => setLines((current) => current.map((line) => (line.key === key ? { ...line, ...change } : line)));
  const pick = (event) => {
    const [file] = event.target.files;
    event.target.value = '';
    if (!file) return;
    reading.reset();
    if (!/\.(docx|xlsx)$/i.test(file.name)) { setProblem('Choisissez un fichier Word (.docx) ou Excel (.xlsx). Pour une photo ou un PDF, ajoutez les activités une par une.'); return; }
    if (file.size > LIMIT) { setProblem('Choisissez un fichier de 2 Mo au plus.'); return; }
    setProblem('');
    const body = new FormData();
    body.append('file', file);
    reading.mutate(body);
  };

  if (!lines) {
    return (
      <section className="life-import" aria-labelledby="import-title">
        <h2 id="import-title">Envoyer un fichier</h2>
        <p>Word ou Excel, avec une activité par ligne : la date, ce qui se passe, l’heure et le lieu. Vous relisez tout avant d’ajouter.</p>
        <div className="button-row">
          <label className={`btn btn-primary${reading.isPending ? ' disabled' : ''}`}>
            {reading.isPending ? 'Lecture…' : 'Choisir le fichier'}
            <input className="sr-only" type="file" accept=".docx,.xlsx" disabled={reading.isPending} onChange={pick} />
          </label>
          <AppButton variant="secondary" onClick={onCancel}>Annuler</AppButton>
        </div>
        {problem || reading.error ? <p className="alert-error" role="alert">{problem || reading.error.message}</p> : null}
      </section>
    );
  }
  return (
    <section className="life-import" aria-labelledby="import-title">
      <h2 id="import-title">{plural(lines.length, 'activité trouvée', 'activités trouvées')}</h2>
      <p>Décochez ce qui n’est pas une activité. Corrigez ce qui a été mal lu.</p>
      <ul className="rows">
        {lines.map((line) => (
          <li key={line.key} className="row-item import-line">
            <label className="check-line">
              <input type="checkbox" checked={line.kept} onChange={(event) => update(line.key, { kept: event.target.checked })} />
              <span><strong>{text(line)}</strong><small>{lineText(line)}</small>{line.warning ? <small className="due">{line.warning}</small> : null}</span>
            </label>
            <button type="button" className="text-action" aria-label={`Corriger ${text(line)}`} onClick={() => setEdited(line)}>Corriger</button>
          </li>
        ))}
      </ul>
      {adding.error ? <p className="alert-error" role="alert">{adding.error.message}</p> : null}
      <div className="button-row">
        <AppButton loading={adding.isPending} disabled={!kept.length} onClick={() => adding.mutate(kept.map((line) => asInput(line)))}>{kept.length > 1 ? `Ajouter les ${kept.length} activités` : 'Ajouter l’activité'}</AppButton>
        <AppButton variant="secondary" disabled={adding.isPending} onClick={onCancel}>Annuler</AppButton>
      </div>
      {edited ? (
        <ActivityForm
          line={edited}
          year={year}
          places={places}
          title="Corriger l’activité"
          confirmLabel="Corriger"
          before={<p className="muted">Dans le fichier : « {edited.source} »</p>}
          onClose={() => setEdited(null)}
          onSubmit={(values) => { update(edited.key, { ...values, warning: null, kept: true }); setEdited(null); }}
        />
      ) : null}
    </section>
  );
}
