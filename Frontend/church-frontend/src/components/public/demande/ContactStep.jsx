import React, { useState } from 'react';
import AppInput from '../../ui/AppInput';
import PhoneField from '../../ui/PhoneField';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { DEFAULT_PHONE_COUNTRY_ISO } from '../../../utils/phone';
import { DEFAULT_FIDELE_NAME, sanitizePersonNameInput } from '../../../utils/personName';

export default function ContactStep() {
  const { draft, patch } = usePublicDemandeDraft();
  const speciale = draft.forfaitNature === 'SPECIALE';
  const [forSomeone, setForSomeone] = useState(Boolean(draft.nomCoursier));

  return (
    <div className="step-fields">
      <p className="step-lead">Votre numéro sert à vous prévenir et à retrouver votre demande.</p>

      <div className="form-field">
        <label htmlFor="fd-phone-national">Téléphone</label>
        <PhoneField
          id="fd-phone"
          required
          countryIso={draft.telCountryIso || DEFAULT_PHONE_COUNTRY_ISO}
          national={draft.telNational || ''}
          onChange={({ countryIso, national, e164 }) => patch({
            telCountryIso: countryIso,
            telNational: national,
            telFidele: e164 || '',
          })}
        />
      </div>

      <div className="form-field">
        <label htmlFor="fd-email">
          E-mail {speciale ? null : <span className="optional">(facultatif)</span>}
        </label>
        <AppInput
          id="fd-email"
          type="email"
          autoComplete="email"
          maxLength={150}
          required={speciale}
          aria-describedby="fd-email-aide"
          value={draft.emailFidele}
          onChange={(event) => patch({ emailFidele: event.target.value })}
        />
        <small id="fd-email-aide" className="muted">
          {speciale
            ? 'La paroisse vous répond à cette adresse.'
            : 'Il sera demandé si vous payez en ligne.'}
        </small>
      </div>

      <div className="form-field">
        <label htmlFor="fd-nom">Nom <span className="optional">(facultatif)</span></label>
        <AppInput
          id="fd-nom"
          autoComplete="name"
          aria-describedby="fd-nom-aide"
          value={[draft.prenomFidele, draft.nomFidele].filter(Boolean).join(' ')}
          onChange={(event) => patch({
            prenomFidele: '',
            nomFidele: sanitizePersonNameInput(event.target.value),
          })}
        />
        <small id="fd-nom-aide" className="muted">
          Sans nom, la paroisse lira « {DEFAULT_FIDELE_NAME} ».
        </small>
      </div>

      {forSomeone ? (
        <div className="form-field">
          <label htmlFor="fd-coursier">Nom de la personne qui dépose la demande</label>
          <AppInput
            id="fd-coursier"
            value={draft.nomCoursier}
            onChange={(event) => patch({ nomCoursier: event.target.value })}
          />
        </div>
      ) : (
        <button type="button" className="text-button" onClick={() => setForSomeone(true)}>
          Je dépose pour quelqu’un d’autre
        </button>
      )}
    </div>
  );
}
