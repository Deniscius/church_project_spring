import React, { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { pastoralRequest } from '../../../services/pastoral.service';

const LIMIT = 2_000_000;

/** Lit les tableaux d’un document Word ; chaque texte touché ouvre une fiche à compléter. */
export default function WordImport({ parishId, what, onPick }) {
  const [problem, setProblem] = useState('');
  const read = useMutation({
    mutationFn: (file) => {
      const body = new FormData();
      body.append('file', file);
      return pastoralRequest(parishId, '/import/apercu', 'POST', body);
    },
  });
  const pick = (event) => {
    const [file] = event.target.files;
    event.target.value = '';
    if (!file) return;
    read.reset();
    if (!file.name.toLowerCase().endsWith('.docx') || file.size > LIMIT) { setProblem('Choisissez un document Word (.docx) de 2 Mo au plus.'); return; }
    setProblem('');
    read.mutate(file);
  };
  const texts = [...new Set((read.data || []).flatMap((row) => row.cells).map((cell) => cell.trim()).filter(Boolean))];
  return (
    <div>
      <p>Choisissez un document contenant des tableaux, puis touchez un texte pour en faire {what}. Rien n’est ajouté sans votre accord.</p>
      <label className="btn btn-secondary">
        {read.isPending ? 'Lecture…' : 'Choisir le document Word'}
        <input className="sr-only" type="file" accept=".docx" disabled={read.isPending} onChange={pick} />
      </label>
      {problem || read.error ? <p className="alert-error" role="alert">{problem || read.error.message}</p> : null}
      {read.data && !texts.length ? <p role="status">Ce document ne contient aucun tableau à reprendre.</p> : null}
      {texts.length ? <ul className="import-texts">{texts.map((text) => <li key={text}><button type="button" onClick={() => onPick(text)}>{text}</button></li>)}</ul> : null}
    </div>
  );
}
