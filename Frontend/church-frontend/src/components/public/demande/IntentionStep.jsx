import React, { useRef } from 'react';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import {
  INTENTION_MAX_LENGTH,
  INTENTION_SUGGESTIONS,
  normalizeIntention,
  sanitizeIntentionInput,
} from '../../../utils/intentionText';
import { formatHeure } from '../../../utils/formatTime';
import { formatJour } from '../../../utils/formatDate';

export default function IntentionStep({ invalid }) {
  const { draft, patch } = usePublicDemandeDraft();
  const fieldRef = useRef(null);
  const remaining = INTENTION_MAX_LENGTH - String(draft.intention || '').length;

  const start = (prefix) => {
    patch({ intention: prefix });
    window.requestAnimationFrame(() => {
      const field = fieldRef.current;
      field?.focus();
      field?.setSelectionRange(prefix.length, prefix.length);
    });
  };

  return (
    <>
      {draft.dateDebut && draft.paroisseNom ? (
        <p className="step-lead">
          Messe du {formatJour(draft.dateDebut)}
          {draft.horaireHeureCelebration ? `, ${formatHeure(draft.horaireHeureCelebration)}` : ''},
          {' '}{draft.paroisseNom}
        </p>
      ) : null}
      <textarea
        ref={fieldRef}
        id="fd-intention"
        className="textarea step-intention"
        aria-label="Votre intention de messe"
        aria-describedby="fd-intention-aide"
        aria-invalid={invalid || undefined}
        rows={4}
        maxLength={INTENTION_MAX_LENGTH}
        value={draft.intention}
        onChange={(event) => patch({ intention: sanitizeIntentionInput(event.target.value) })}
        onBlur={(event) => patch({ intention: normalizeIntention(event.target.value) })}
      />
      <p id="fd-intention-aide" className="muted step-hint">
        {remaining < 60
          ? `Encore ${remaining} caractère${remaining > 1 ? 's' : ''} possible${remaining > 1 ? 's' : ''}.`
          : 'Quelques mots suffisent.'}
      </p>

      {/* Une fois l’intention écrite, une idée l’effacerait : la liste disparaît. */}
      {!draft.intention?.trim() ? (
        <section aria-labelledby="idees-titre">
          <h2 id="idees-titre" className="step-subtitle">Besoin d’une idée ?</h2>
          <ul className="line-list">
            {INTENTION_SUGGESTIONS.map((suggestion) => (
              <li key={suggestion.id}>
                <button type="button" className="line-link" onClick={() => start(suggestion.prefix)}>
                  {suggestion.label}
                </button>
              </li>
            ))}
          </ul>
        </section>
      ) : null}
    </>
  );
}
