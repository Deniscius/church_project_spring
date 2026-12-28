import React, { useState } from 'react';
import AppInput from '../../ui/AppInput';
import PhoneField from '../../ui/PhoneField';
import PaymentChoice from '../PaymentChoice';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { isOnlineMode, paymentModeLabel } from '../../../constants/paymentModes';
import { formatCurrency } from '../../../utils/formatCurrency';
import { draftCelebration } from '../../../utils/celebrationText';
import { DEFAULT_PHONE_COUNTRY_ISO } from '../../../utils/phone';
import { DEFAULT_FIDELE_NAME, sanitizePersonNameInput } from '../../../utils/personName';

function EmailField({ speciale, required }) {
  const { draft, patch } = usePublicDemandeDraft();
  let help = 'Pour recevoir aussi les nouvelles par e-mail.';
  if (speciale) help = 'La paroisse vous répond à cette adresse.';
  else if (required) help = 'La confirmation du paiement y est envoyée.';
  return (
    <div className="form-field">
      <label htmlFor="fd-email">E-mail</label>
      <AppInput
        id="fd-email"
        type="email"
        autoComplete="email"
        maxLength={150}
        required={required}
        aria-describedby="fd-email-aide"
        value={draft.emailFidele}
        onChange={(event) => patch({ emailFidele: event.target.value })}
      />
      <small id="fd-email-aide" className="muted">{help}</small>
    </div>
  );
}

/** Dernière étape : relire, laisser son numéro, choisir le paiement, envoyer. */
export default function SendStep({ onEdit, onReset }) {
  const { draft, dispatch, patch } = usePublicDemandeDraft();
  const speciale = draft.forfaitNature === 'SPECIALE';
  const online = isOnlineMode(draft.typePaiementMode);
  const needsEmail = speciale || online;
  const [more, setMore] = useState(Boolean(draft.nomFidele || draft.prenomFidele || draft.nomCoursier));

  return (
    <>
      <div className="recap">
        <div>
          <p><strong>{draft.intention}</strong></p>
          <button type="button" className="text-button" onClick={() => onEdit('fd-intention')} aria-label="Modifier l’intention">Modifier</button>
        </div>
        <div>
          <p>
            <strong>{draftCelebration(draft)}</strong>
            <br />
            {draft.paroisseNom}
            <br />
            {formatCurrency(draft.forfaitMontant)}
          </p>
          <button type="button" className="text-button" onClick={() => onEdit('fd-messe')} aria-label="Modifier la messe">Modifier</button>
        </div>
      </div>

      <div className="step-fields">
        <div className="form-field">
          <label htmlFor="fd-phone-national">Votre téléphone</label>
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
      </div>

      <PaymentChoice
        legend={speciale ? 'Comment souhaitez-vous payer ?' : 'Comment payer ?'}
        value={draft.typePaiementPublicId}
        onChange={(type) => dispatch({
          type: 'SELECT_PAIEMENT',
          payload: { publicId: type.publicId, libelle: paymentModeLabel(type.mode, type.libelle), mode: type.mode },
        })}
      />

      <p className="muted" role="status">
        {speciale ? 'Vous ne payez rien aujourd’hui : la paroisse doit d’abord accepter cette messe.' : null}
        {!speciale && online ? 'Des frais de paiement s’ajoutent. Ils s’affichent à l’écran suivant, avant de payer.' : null}
        {!speciale && draft.typePaiementMode === 'ESPECES'
          ? `Vous paierez ${formatCurrency(draft.forfaitMontant)} au secrétariat, avant la messe.`
          : null}
      </p>

      <div className="step-fields">
        {needsEmail ? <EmailField speciale={speciale} required /> : null}
        {more ? (
          <>
            <div className="form-field">
              <label htmlFor="fd-nom">Votre nom <span className="optional">(facultatif)</span></label>
              <AppInput
                id="fd-nom"
                autoComplete="name"
                aria-describedby="fd-nom-aide"
                value={[draft.prenomFidele, draft.nomFidele].filter(Boolean).join(' ')}
                onChange={(event) => patch({ prenomFidele: '', nomFidele: sanitizePersonNameInput(event.target.value) })}
              />
              <small id="fd-nom-aide" className="muted">Sans nom, la paroisse lira « {DEFAULT_FIDELE_NAME} ».</small>
            </div>
            {needsEmail ? null : <EmailField />}
            <div className="form-field">
              <label htmlFor="fd-coursier">
                Déposé par <span className="optional">(si ce n’est pas vous)</span>
              </label>
              <AppInput
                id="fd-coursier"
                value={draft.nomCoursier}
                onChange={(event) => patch({ nomCoursier: event.target.value })}
              />
            </div>
          </>
        ) : (
          <button type="button" className="text-button" onClick={() => setMore(true)}>
            {needsEmail ? 'Ajouter mon nom' : 'Ajouter mon nom ou mon e-mail'}
          </button>
        )}
      </div>

      <button type="button" className="text-button text-button--quiet" onClick={onReset}>
        Tout effacer et recommencer
      </button>
    </>
  );
}
