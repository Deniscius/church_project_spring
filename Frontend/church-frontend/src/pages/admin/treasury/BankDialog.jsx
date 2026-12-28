import React, { useState } from 'react';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import BankNameField from '../../../components/ui/BankNameField';
import { validateRibTogo } from '../../../utils/ribTogo';

export default function BankDialog({ parish, busy, error, onClose, onSubmit }) {
  const [draft, setDraft] = useState(() => ({
    titulaireCompte: parish?.titulaireCompte || '',
    nomBanque: parish?.nomBanque || '',
    ibanOrRib: parish?.ibanOrRib || '',
    email: parish?.email || '',
    telephone: parish?.telephone || '',
  }));
  const [checked, setChecked] = useState(false);
  const change = (key) => (event) => setDraft({ ...draft, [key]: event.target.value });
  const rib = validateRibTogo(draft.ibanOrRib, draft.nomBanque);
  const problems = {
    titulaireCompte: draft.titulaireCompte.trim() ? '' : 'Écrivez le nom du titulaire.',
    nomBanque: draft.nomBanque.trim() ? '' : 'Choisissez la banque.',
    ibanOrRib: !draft.ibanOrRib.trim() ? 'Écrivez le numéro de compte.' : rib.valid ? '' : rib.message,
  };
  const shown = (key) => (checked ? problems[key] : '');
  const submit = () => {
    setChecked(true);
    if (Object.values(problems).some(Boolean)) return;
    onSubmit(Object.fromEntries(Object.entries({ ...draft, ibanOrRib: rib.normalized }).map(([key, value]) => [key, value.trim()])));
  };

  return (
    <AppDialog open title="Compte bancaire de la paroisse" confirmLabel="Enregistrer" cancelLabel="Revenir" size="lg" busy={busy} onCancel={onClose} onConfirm={submit}>
      <div className="dialog-form">
        <div className="form-field">
          <label htmlFor="bank-holder">Titulaire du compte</label>
          <AppInput id="bank-holder" maxLength={150} value={draft.titulaireCompte} aria-invalid={Boolean(shown('titulaireCompte'))} aria-describedby="bank-holder-error" onChange={change('titulaireCompte')} />
          <span id="bank-holder-error" className="field-error">{shown('titulaireCompte')}</span>
        </div>
        <div className="form-field">
          <label htmlFor="bank-name">Banque</label>
          <BankNameField id="bank-name" value={draft.nomBanque} onChange={(nomBanque) => setDraft((current) => ({ ...current, nomBanque }))} />
          <span className="field-error">{shown('nomBanque')}</span>
        </div>
        <div className="form-field">
          <label htmlFor="bank-rib">RIB ou IBAN</label>
          <AppInput id="bank-rib" maxLength={80} spellCheck={false} autoComplete="off" value={draft.ibanOrRib} aria-invalid={Boolean(shown('ibanOrRib'))} aria-describedby="bank-rib-hint" onChange={change('ibanOrRib')} />
          <small id="bank-rib-hint" className={shown('ibanOrRib') ? 'field-error' : ''}>{shown('ibanOrRib') || 'Commence par TG, 24 ou 28 caractères. Les espaces ne comptent pas.'}</small>
        </div>
        <div className="field-pair">
          <div className="form-field">
            <label htmlFor="bank-email">E-mail de la paroisse</label>
            <AppInput id="bank-email" type="email" maxLength={150} value={draft.email} onChange={change('email')} />
          </div>
          <div className="form-field">
            <label htmlFor="bank-phone">Téléphone</label>
            <AppInput id="bank-phone" type="tel" maxLength={50} value={draft.telephone} onChange={change('telephone')} />
          </div>
        </div>
        {error ? <p className="alert-error" role="alert">{error}</p> : null}
      </div>
    </AppDialog>
  );
}
