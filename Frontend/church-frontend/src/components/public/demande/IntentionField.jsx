import React, { useRef } from 'react';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import {
  INTENTION_MAX_LENGTH,
  INTENTION_SUGGESTIONS,
  normalizeIntention,
  sanitizeIntentionInput,
} from '../../../utils/intentionText';

/** L’intention, avec des débuts de phrase tant que rien n’est écrit. */
export default function IntentionField({ invalid, label = 'Votre intention' }) {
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
    <section>
      <h2><label htmlFor="fd-intention">{label}</label></h2>
      <textarea
        ref={fieldRef}
        id="fd-intention"
        className="textarea step-intention"
        aria-describedby={remaining < 60 ? 'fd-intention-aide' : undefined}
        aria-invalid={invalid || undefined}
        rows={2}
        maxLength={INTENTION_MAX_LENGTH}
        value={draft.intention}
        onChange={(event) => patch({ intention: sanitizeIntentionInput(event.target.value) })}
        onBlur={(event) => patch({ intention: normalizeIntention(event.target.value) })}
      />
      {remaining < 60 ? (
        <p id="fd-intention-aide" className="muted">
          {`Encore ${remaining} caractère${remaining > 1 ? 's' : ''} possible${remaining > 1 ? 's' : ''}.`}
        </p>
      ) : null}

      {/* Une fois l’intention écrite, une idée l’effacerait : les idées disparaissent. */}
      {!draft.intention?.trim() ? (
        <div className="ideas" role="group" aria-label="Commencer par">
          {INTENTION_SUGGESTIONS.map((suggestion) => (
            <button key={suggestion.id} type="button" className="slot" onClick={() => start(suggestion.prefix)}>
              {suggestion.label}
            </button>
          ))}
        </div>
      ) : null}
    </section>
  );
}
