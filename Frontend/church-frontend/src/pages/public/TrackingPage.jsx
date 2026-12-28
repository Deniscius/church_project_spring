import React, { useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import AppButton from '../../components/ui/AppButton';
import AppInput from '../../components/ui/AppInput';
import Chevron from '../../components/ui/Chevron';
import PhoneField from '../../components/ui/PhoneField';
import { requestService } from '../../services/request.service';
import { DEFAULT_PHONE_COUNTRY_ISO, toE164 } from '../../utils/phone';
import { goToTrackingResult } from '../../utils/sensitiveNav';
import { normalizeTrackingCode } from '../../utils/trackingCode';

/** La réponse publique ne contient volontairement que les codes de suivi. */
function codesOf(response) {
  const codes = response?.codes || (response?.demandes || []).map((demande) => demande?.codeSuivie);
  return [...new Set((codes || []).filter(Boolean))];
}

export default function TrackingPage() {
  const navigate = useNavigate();
  const [phone, setPhone] = useState({ countryIso: DEFAULT_PHONE_COUNTRY_ISO, national: '' });
  const [phoneError, setPhoneError] = useState('');
  const [codes, setCodes] = useState([]);
  const [busy, setBusy] = useState(false);
  const busyRef = useRef(false);
  const [code, setCode] = useState('');
  const [codeError, setCodeError] = useState('');

  const searchPhone = async (event) => {
    event.preventDefault();
    if (busyRef.current) return;
    setCodes([]);
    const e164 = toE164(phone.countryIso, phone.national);
    if (!e164) {
      setPhoneError('Écrivez le numéro donné avec votre demande.');
      return;
    }
    setPhoneError('');
    busyRef.current = true;
    setBusy(true);
    try {
      const found = codesOf(await requestService.lookupByPhone(e164));
      if (found.length === 1) goToTrackingResult(navigate, found[0]);
      else if (found.length) setCodes(found);
      else setPhoneError('Aucune demande n’a été faite avec ce numéro.');
    } catch (error) {
      setPhoneError(error instanceof Error ? error.message : 'Recherche impossible. Réessayez.');
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  };

  const searchCode = (event) => {
    event.preventDefault();
    const clean = normalizeTrackingCode(code);
    if (!clean) {
      setCodeError('Écrivez le code de votre reçu. Il commence par MS.');
      return;
    }
    goToTrackingResult(navigate, clean);
  };

  return (
    <div className="site-width page page--narrow">
      <h1>Retrouver ma demande</h1>
      <p className="page-lead">Le téléphone donné avec votre demande suffit.</p>

      <form onSubmit={searchPhone} noValidate>
        <div className="form-field">
          <label htmlFor="track-phone-national">Téléphone</label>
          <PhoneField
            id="track-phone"
            required
            countryIso={phone.countryIso}
            national={phone.national}
            onChange={({ countryIso, national }) => {
              setPhone({ countryIso, national });
              setPhoneError('');
              setCodes([]);
            }}
          />
          {phoneError ? <p className="field-error" role="alert">{phoneError}</p> : null}
        </div>
        <AppButton type="submit" className="btn-wide" loading={busy}>Chercher mes demandes</AppButton>
      </form>

      {codes.length ? (
        <section className="tracking-found" aria-live="polite">
          <h2>{codes.length} demandes trouvées</h2>
          <ul className="line-list">
            {codes.map((item) => (
              <li key={item}>
                <button type="button" className="line-link" onClick={() => goToTrackingResult(navigate, item)}>
                  {item}
                  <Chevron />
                </button>
              </li>
            ))}
          </ul>
        </section>
      ) : null}

      <form onSubmit={searchCode} className="tracking-code-form" noValidate>
        <h2>Vous avez le code ?</h2>
        <div className="form-field">
          <label htmlFor="track-code">Code de suivi</label>
          <AppInput
            id="track-code"
            value={code}
            autoComplete="off"
            autoCapitalize="characters"
            spellCheck={false}
            aria-describedby="track-code-aide"
            onChange={(event) => { setCode(event.target.value.toUpperCase()); setCodeError(''); }}
          />
          <small id="track-code-aide" className="muted">Il est écrit sur votre reçu, par exemple MS-SP-AB12CD34EF.</small>
          {codeError ? <p className="field-error" role="alert">{codeError}</p> : null}
        </div>
        <AppButton type="submit" variant="secondary" className="btn-wide">Voir cette demande</AppButton>
      </form>
    </div>
  );
}
