import React, { useState } from 'react';
import AppInput from '../../ui/AppInput';
import PhoneField from '../../ui/PhoneField';
import PaymentChoice from '../PaymentChoice';
import PaymentFeeBreakdown from '../PaymentFeeBreakdown';
import { usePaymentFees } from '../../../hooks/queries/usePaymentFees';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { paymentModeLabel } from '../../../constants/paymentModes';
import { formatCurrency } from '../../../utils/formatCurrency';
import { draftCelebration } from '../../../utils/celebrationText';
import { DEFAULT_PHONE_COUNTRY_ISO } from '../../../utils/phone';
import { DEFAULT_FIDELE_NAME, sanitizePersonNameInput } from '../../../utils/personName';

function EmailField({ speciale }) {
  const { draft, patch } = usePublicDemandeDraft();
  return (
    <div className="form-field">
      <label htmlFor="fd-email">E-mail</label>
      <AppInput
        id="fd-email"
        type="email"
        autoComplete="email"
        maxLength={150}
        required
        aria-describedby="fd-email-aide"
        value={draft.emailFidele}
        onChange={(event) => patch({ emailFidele: event.target.value })}
      />
      <small id="fd-email-aide" className="muted">
        {speciale ? 'La paroisse vous répond à cette adresse.' : 'La confirmation du paiement y est envoyée.'}
      </small>
    </div>
  );
}

/** Dernière étape : relire, laisser son numéro, choisir le paiement, envoyer. */
export default function SendStep({ onEdit, onReset }) {
  const { draft, dispatch, patch } = usePublicDemandeDraft();
  const speciale = draft.forfaitNature === 'SPECIALE';
  const fees = usePaymentFees(draft.forfaitMontant);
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
        <EmailField speciale={speciale} />
      </div>

      <PaymentChoice
        legend={speciale ? 'Comment souhaitez-vous payer ?' : 'Comment payer ?'}
        fees={fees}
        value={draft.typePaiementPublicId}
        onChange={(type) => dispatch({
          type: 'SELECT_PAIEMENT',
          payload: { publicId: type.publicId, libelle: paymentModeLabel(type.mode, type.libelle), mode: type.mode },
        })}
      />

      <div role="status">
        {draft.typePaiementMode ? <PaymentFeeBreakdown quote={fees?.[draft.typePaiementMode]} /> : null}
        {speciale ? <p className="muted">Vous ne payez rien aujourd’hui : la paroisse doit d’abord accepter cette messe.</p> : null}
      </div>

      <div className="step-fields">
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
            Ajouter mon nom
          </button>
        )}
      </div>

      <button type="button" className="text-button text-button--quiet" onClick={onReset}>
        Tout effacer et recommencer
      </button>
    </>
  );
}
