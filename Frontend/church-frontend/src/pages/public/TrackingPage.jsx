import React, { useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import AppButton from '../../components/ui/AppButton';
import AppInput from '../../components/ui/AppInput';
import PhoneField from '../../components/ui/PhoneField';
import { requestService } from '../../services/request.service';
import { DEFAULT_PHONE_COUNTRY_ISO, toE164 } from '../../utils/phone';
import { goToTrackingResult } from '../../utils/sensitiveNav';
import { normalizeTrackingCode } from '../../utils/trackingCode';

export default function TrackingPage() {
  const navigate = useNavigate();
  const [phone, setPhone] = useState({ countryIso: DEFAULT_PHONE_COUNTRY_ISO, national: '' });
  const [phoneError, setPhoneError] = useState('');
  const [sent, setSent] = useState(false);
  const [busy, setBusy] = useState(false);
  const busyRef = useRef(false);
  const [code, setCode] = useState('');
  const [codeError, setCodeError] = useState('');

  const searchCode = (event) => {
    event.preventDefault();
    const clean = normalizeTrackingCode(code);
    if (!clean) {
      setCodeError('Écrivez le code de votre reçu. Il commence par MS.');
      return;
    }
    goToTrackingResult(navigate, clean);
  };

  const sendCodes = async (event) => {
    event.preventDefault();
    if (busyRef.current) return;
    const e164 = toE164(phone.countryIso, phone.national);
    if (!e164) {
      setPhoneError('Écrivez le numéro donné avec votre demande.');
      return;
    }
    setPhoneError('');
    busyRef.current = true;
    setBusy(true);
    try {
      await requestService.sendCodesByPhone(e164);
      setSent(true);
    } catch (error) {
      setPhoneError(error instanceof Error ? error.message : 'Envoi impossible. Réessayez.');
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  };

  return (
    <div className="site-width page page--narrow">
      <h1>Retrouver ma demande</h1>

      <form onSubmit={searchCode} noValidate>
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
        <AppButton type="submit" className="btn-wide">Voir ma demande</AppButton>
      </form>

      <form onSubmit={sendCodes} className="tracking-code-form" noValidate>
        <h2>Vous n’avez plus le code ?</h2>
        {sent ? (
          <div role="status" className="stack">
            <p>Si une demande a été faite avec ce numéro et une adresse e-mail, son code arrive dans cette boîte. Pensez à regarder les courriers indésirables.</p>
            <p>Rien reçu ? Le secrétariat de votre paroisse peut vous redonner le code.</p>
            <button type="button" className="text-action" onClick={() => setSent(false)}>Essayer un autre numéro</button>
          </div>
        ) : (
          <>
            <div className="form-field">
              <label htmlFor="track-phone-national">Téléphone donné avec la demande</label>
              <PhoneField
                id="track-phone"
                required
                countryIso={phone.countryIso}
                national={phone.national}
                onChange={({ countryIso, national }) => {
                  setPhone({ countryIso, national });
                  setPhoneError('');
                }}
              />
              <small className="muted">Nous envoyons le code à l’adresse e-mail de la demande.</small>
              {phoneError ? <p className="field-error" role="alert">{phoneError}</p> : null}
            </div>
            <AppButton type="submit" variant="secondary" className="btn-wide" loading={busy}>Recevoir mes codes</AppButton>
          </>
        )}
      </form>
    </div>
  );
}
