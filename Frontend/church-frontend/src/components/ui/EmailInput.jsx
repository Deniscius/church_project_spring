import React, { useState } from 'react';
import { emailError, emailSuggestion } from '../../utils/email';
import AppInput from './AppInput';

/**
 * Champ d’adresse e-mail : signale une adresse mal écrite en quittant le champ
 * et propose la correction d’une faute de frappe (« gmial.com »).
 * problem : message venu du formulaire, affiché au même endroit.
 */
export default function EmailInput({ id, label = 'E-mail', optional = false, value, onChange, hint, problem = '', autoComplete = 'email', ...props }) {
  const [left, setLeft] = useState(false);
  const error = problem || (left ? emailError(value) : '');
  const suggestion = left && !error ? emailSuggestion(value) : null;
  const described = [hint && `${id}-aide`, error && `${id}-erreur`].filter(Boolean).join(' ') || undefined;
  return (
    <div className="form-field">
      {typeof label === 'string' ? <label htmlFor={id}>{label}{optional ? <> <span className="optional">(facultatif)</span></> : null}</label> : label}
      <AppInput
        id={id}
        type="email"
        inputMode="email"
        autoComplete={autoComplete}
        autoCapitalize="none"
        spellCheck={false}
        maxLength={150}
        aria-describedby={described}
        aria-invalid={Boolean(error)}
        value={value}
        onBlur={() => setLeft(true)}
        onChange={(event) => { setLeft(false); onChange(event.target.value); }}
        {...props}
      />
      <div role="status">
        {suggestion ? (
          <p className="email-suggestion">
            Vouliez-vous écrire{' '}
            <button type="button" className="link-button" onClick={() => onChange(suggestion)}>{suggestion}</button>{' '}?
          </p>
        ) : null}
      </div>
      {error ? <p id={`${id}-erreur`} className="field-error" role="alert">{error}</p> : null}
      {hint ? <small id={`${id}-aide`} className="muted">{hint}</small> : null}
    </div>
  );
}
