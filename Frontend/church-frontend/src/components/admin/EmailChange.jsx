import React, { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { emailError } from '../../utils/email';
import { isMadeUpEmail } from '../../utils/madeUpEmail';
import AppButton from '../ui/AppButton';
import AppInput from '../ui/AppInput';
import EmailInput from '../ui/EmailInput';

/**
 * Changer une adresse e-mail : l’écrire, puis recopier le code reçu à cette adresse.
 * send(adresse) envoie le code ; confirm(code) enregistre l’adresse et rend la fiche à jour.
 */
export default function EmailChange({ id, current, verified, send, confirm, onSaved, hint }) {
  const usable = current && !isMadeUpEmail(current) ? current : '';
  const [open, setOpen] = useState(false);
  const [email, setEmail] = useState('');
  const [code, setCode] = useState('');
  const [problem, setProblem] = useState('');
  // Le message s’affiche sous le champ : le ramener à l’écran, hors de la barre du bas sur téléphone.
  const showField = (fieldId) => () => {
    const field = document.getElementById(fieldId);
    field?.focus({ preventScroll: true });
    field?.scrollIntoView({ block: 'center' });
  };
  const sending = useMutation({ mutationFn: () => send(email.trim()), onSuccess: () => setCode(''), onError: showField(id) });
  const confirming = useMutation({
    mutationFn: () => confirm(code),
    onSuccess: (saved) => { setOpen(false); sending.reset(); onSaved(saved); },
    onError: showField(`${id}-code`),
  });
  const sent = sending.isSuccess ? sending.data : null;

  const start = () => { setEmail(verified ? '' : usable); setProblem(''); sending.reset(); confirming.reset(); setOpen(true); };
  const askCode = (event) => {
    event?.preventDefault();
    const wrong = email.trim() ? emailError(email) : 'Écrivez votre adresse e-mail.';
    setProblem(wrong || '');
    confirming.reset();
    if (!wrong) sending.mutate();
  };
  const finish = (event) => {
    event.preventDefault();
    const wrong = /^\d{6}$/.test(code) ? '' : 'Recopiez les 6 chiffres reçus par e-mail.';
    setProblem(wrong);
    if (!wrong) confirming.mutate();
  };

  if (!open) {
    return (
      <div className="email-line">
        <p>
          <strong>{usable || 'Aucune adresse'}</strong>
          {usable ? <small className={verified ? '' : 'is-waiting'}>{verified ? 'Confirmée' : 'Pas encore confirmée'}</small> : null}
        </p>
        <button type="button" className="text-action" onClick={start}>{!usable ? 'Ajouter une adresse' : verified ? 'Changer d’adresse' : 'Confirmer ou changer'}</button>
      </div>
    );
  }
  if (sent) {
    const codeProblem = problem || confirming.error?.message;
    return (
      <form className="email-steps" onSubmit={finish} noValidate>
        <p role="status">Un code vient de partir à <strong>{sent.email}</strong>. Regardez aussi dans les indésirables.</p>
        <div className="form-field">
          <label htmlFor={`${id}-code`}>Code reçu</label>
          <AppInput
            id={`${id}-code`}
            className="code-input"
            inputMode="numeric"
            autoComplete="one-time-code"
            autoFocus
            maxLength={7}
            aria-describedby={codeProblem ? `${id}-code-aide ${id}-code-erreur` : `${id}-code-aide`}
            aria-invalid={Boolean(codeProblem)}
            value={code}
            onChange={(event) => { setProblem(''); confirming.reset(); setCode(event.target.value.replace(/\D/g, '').slice(0, 6)); }}
          />
          {codeProblem ? <p id={`${id}-code-erreur`} className="field-error" role="alert">{codeProblem}</p> : null}
          <small id={`${id}-code-aide`}>6 chiffres, valables {sent.expiresInMinutes} minutes</small>
        </div>
        <div className="button-row">
          <AppButton type="submit" loading={confirming.isPending}>Confirmer l’adresse</AppButton>
          <button type="button" className="text-action" onClick={() => { setProblem(''); confirming.reset(); sending.reset(); }}>Corriger l’adresse ou recevoir un autre code</button>
        </div>
      </form>
    );
  }
  return (
    <form className="email-steps" onSubmit={askCode} noValidate>
      <EmailInput id={id} label="Adresse e-mail" value={email} hint={hint} problem={problem || sending.error?.message} autoFocus onChange={(value) => { setProblem(''); sending.reset(); setEmail(value); }} />
      <div className="button-row">
        <AppButton type="submit" loading={sending.isPending}>Recevoir le code</AppButton>
        <button type="button" className="text-action" onClick={() => setOpen(false)}>Annuler</button>
      </div>
    </form>
  );
}
