import React, { useMemo, useState } from 'react';
import AppSelect from './AppSelect';
import {
  DEFAULT_PHONE_COUNTRY_ISO,
  getPhoneCountry,
  PHONE_COUNTRIES,
  toE164,
  validatePhoneForCountry,
  digitsOnly,
} from '../../utils/phone';

/**
 * Sélecteur pays + numéro national (stockage E.164 via onChange).
 * @param {boolean} required — si false, vide = OK ; sinon validation stricte.
 */
export default function PhoneField({
  id = 'phone',
  countryIso = DEFAULT_PHONE_COUNTRY_ISO,
  national = '',
  onChange,
  required = false,
  disabled = false,
  helpHint,
  problem = '',
}) {
  // L’erreur attend la sortie du champ : un numéro en cours de saisie n’est pas faux.
  const [left, setLeft] = useState(false);
  const iso = countryIso || DEFAULT_PHONE_COUNTRY_ISO;
  const country = getPhoneCountry(iso);
  const hasDigits = Boolean(digitsOnly(national));
  const check = hasDigits || required
    ? validatePhoneForCountry(iso, national)
    : { ok: true, message: null, e164: '' };

  const error = left && hasDigits && !check.ok ? check.message : problem;
  const showError = Boolean(error);

  const countryOptions = useMemo(
    () => PHONE_COUNTRIES.map((c) => ({
      value: c.iso,
      label: `${c.flag} ${c.name} (+${c.dial})`,
      short: `${c.flag} +${c.dial}`,
    })),
    []
  );

  function apply(nextIso, nextNational) {
    const e164 = toE164(nextIso, nextNational) || '';
    onChange?.({
      countryIso: nextIso,
      national: nextNational,
      e164,
    });
  }

  return (
    <div className="stack" style={{ gap: 6 }}>
      <div className="phone-row">
        <AppSelect
          id={`${id}-country`}
          className="phone-country"
          aria-label={`Pays : ${country?.name || ''} +${country?.dial || ''}`}
          searchable
          searchPlaceholder="Pays…"
          value={iso}
          options={countryOptions}
          disabled={disabled}
          onChange={(nextIso) => apply(nextIso, national || '')}
        />
        <input
          id={`${id}-national`}
          type="tel"
          className="input"
          autoComplete="tel-national"
          inputMode="tel"
          value={national || ''}
          disabled={disabled}
          onChange={(e) => apply(iso, e.target.value)}
          onBlur={() => setLeft(true)}
          aria-invalid={showError}
          aria-describedby={showError || helpHint ? `${id}-hint` : undefined}
          aria-label="Numéro de téléphone"
        />
      </div>
      {showError || helpHint ? (
        <small id={`${id}-hint`} className={showError ? 'text-red-600' : 'muted'}>
          {error || helpHint}
        </small>
      ) : null}
    </div>
  );
}
