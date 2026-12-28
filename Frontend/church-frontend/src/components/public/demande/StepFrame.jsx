import React from 'react';
import { Link } from 'react-router-dom';
import Chevron from '../../ui/Chevron';
import AppButton from '../../ui/AppButton';

/**
 * Cadre d’une étape : retour, progression, une question, un bouton.
 * onBack absent : le retour ramène à l’accueil.
 */
export default function StepFrame({
  step,
  total,
  title,
  onBack,
  errors = [],
  note = null,
  actionLabel,
  onAction,
  busy = false,
  hideAction = false,
  children,
}) {
  return (
    <div className="step-page">
      <header className="step-top">
        <div className="step-width step-top-bar">
          {onBack ? (
            <button type="button" className="step-back" onClick={onBack} disabled={busy}>
              <Chevron back />
              Retour
            </button>
          ) : (
            <Link className="step-back" to="/">
              <Chevron back />
              Retour
            </Link>
          )}
          <span className="step-count">Étape {step} sur {total}</span>
        </div>
        <div className="step-progress" aria-hidden="true">
          <span style={{ width: `${(step / total) * 100}%` }} />
        </div>
      </header>

      <main id="contenu-principal" className="step-width step-body">
        <h1 className="step-title" tabIndex={-1}>{title}</h1>
        {children}
      </main>

      {hideAction ? null : (
        <footer className="step-foot">
          <div className="step-width">
            {errors.length ? (
              <div className="step-errors" role="alert">
                {errors.map((message) => <p key={message}>{message}</p>)}
              </div>
            ) : note}
            <AppButton className="step-action" onClick={onAction} loading={busy}>
              {actionLabel}
            </AppButton>
          </div>
        </footer>
      )}
    </div>
  );
}
