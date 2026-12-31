import React, { useState } from 'react';
import { parseStoredPhone, validateOptionalPhone } from '../../utils/phone';
import { parishTodayIso } from '../../utils/parishCalendar';
import { BAPTISM } from '../../utils/catechism';
import AppButton from '../ui/AppButton';
import AppInput from '../ui/AppInput';
import CheckLine from '../ui/CheckLine';
import PhoneField from '../ui/PhoneField';
import ViewTabs from '../ui/ViewTabs';
import './catechism.css';

const BLANK = { lastName: '', firstNames: '', birthDate: '', baptism: null, baptisedOn: '', baptisedAt: '', guardianName: '', guardianConsent: false, version: 0 };
const orNull = (value) => value?.trim() || null;

/** Fiche d’un catéchisé, sur une seule page. adult : la personne répond d’elle-même. children : le choix du groupe. */
export default function PersonForm({ person, adult = false, submitLabel, busy, error, check, onSubmit, onCancel, children }) {
  const [values, setValues] = useState(() => ({ ...BLANK, ...Object.fromEntries(Object.keys(BLANK).map((key) => [key, person?.[key] ?? BLANK[key]])) }));
  const [phone, setPhone] = useState(() => parseStoredPhone(person?.guardianPhone || ''));
  const [problem, setProblem] = useState('');
  const change = (part) => { setProblem(''); setValues((current) => ({ ...current, ...part })); };
  const text = (name) => ({ id: `person-${name}`, value: values[name], onChange: (event) => change({ [name]: event.target.value }) });
  const today = parishTodayIso();

  const submit = (event) => {
    event.preventDefault();
    const number = validateOptionalPhone(phone.countryIso, phone.national);
    const [message, field] = [
      [!values.lastName.trim() && 'Écrivez le nom.', 'person-lastName'],
      [!values.firstNames.trim() && 'Écrivez les prénoms.', 'person-firstNames'],
      [!values.baptism && 'Indiquez si la personne est baptisée. Si vous ne savez pas, choisissez « À vérifier ».', null],
      [!number.ok && number.message, 'person-phone-national'],
      [check?.(), null],
    ].find(([found]) => found) || [];
    if (message) { setProblem(message); if (field) document.getElementById(field)?.focus(); return; }
    const baptised = values.baptism === 'YES';
    onSubmit({
      ...values, lastName: values.lastName.trim(), firstNames: values.firstNames.trim(), birthDate: values.birthDate || null,
      baptisedOn: baptised ? values.baptisedOn || null : null, baptisedAt: baptised ? orNull(values.baptisedAt) : null,
      guardianName: orNull(values.guardianName), guardianPhone: phone.national ? phone.e164 || number.e164 : null,
    });
  };

  return (
    <form className="person-form" noValidate onSubmit={submit}>
      <div className="form-field"><label htmlFor="person-lastName">Nom</label><AppInput maxLength={100} autoComplete="off" {...text('lastName')} /></div>
      <div className="form-field"><label htmlFor="person-firstNames">Prénoms</label><AppInput maxLength={150} autoComplete="off" {...text('firstNames')} /></div>
      <div className="form-field"><label htmlFor="person-birthDate">Date de naissance <span className="optional">(si vous la connaissez)</span></label><AppInput type="date" max={today} {...text('birthDate')} /></div>
      <div className="form-field"><span className="field-label">Déjà baptisé(e) ?</span><ViewTabs label="Déjà baptisé(e) ?" options={BAPTISM} value={values.baptism} onChange={(baptism) => change({ baptism })} /></div>
      {values.baptism === 'YES' ? (
        <>
          <div className="form-field"><label htmlFor="person-baptisedOn">Date du baptême <span className="optional">(facultatif)</span></label><AppInput type="date" max={today} {...text('baptisedOn')} /></div>
          <div className="form-field"><label htmlFor="person-baptisedAt">Paroisse du baptême <span className="optional">(facultatif)</span></label><AppInput maxLength={150} {...text('baptisedAt')} /></div>
        </>
      ) : null}
      <div className="form-field"><label htmlFor="person-guardianName">{adult ? 'Personne à prévenir' : 'Parent à joindre'}{adult ? <span className="optional"> (facultatif)</span> : null}</label><AppInput maxLength={150} autoComplete="off" {...text('guardianName')} /></div>
      <div className="form-field"><label htmlFor="person-phone-national">Son téléphone</label><PhoneField id="person-phone" countryIso={phone.countryIso} national={phone.national} onChange={(next) => { setProblem(''); setPhone(next); }} /></div>
      {children ? <div className="full">{children}</div> : null}
      <div className="full"><CheckLine label={adult ? 'La personne accepte que la paroisse garde ces informations.' : 'Le parent accepte que la paroisse garde ces informations.'} hint={values.guardianConsent ? null : 'Vous pourrez le cocher plus tard, quand vous aurez son accord.'} checked={values.guardianConsent} onChange={(guardianConsent) => change({ guardianConsent })} /></div>
      {problem || error ? <p className="alert-error full" role="alert">{problem || error.message}</p> : null}
      <div className="button-row full">
        <AppButton type="submit" loading={busy}>{submitLabel(values)}</AppButton>
        {onCancel ? <AppButton variant="secondary" onClick={onCancel}>Annuler</AppButton> : null}
      </div>
      <p className="muted full">Visible du secrétariat et du clergé. Le catéchiste voit seulement le nom.</p>
    </form>
  );
}
