import React, { useEffect, useState } from 'react';
import AppInput from '../../ui/AppInput';
import EmailInput from '../../ui/EmailInput';
import PhoneField from '../../ui/PhoneField';
import PaymentChoice from '../PaymentChoice';
import { usePaymentFees } from '../../../hooks/queries/usePaymentFees';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { useTypePaiementsPublicQuery } from '../../../hooks/queries/usePublicReferentiel';
import { paymentModeLabel } from '../../../constants/paymentModes';
import { formatCurrency } from '../../../utils/formatCurrency';
import { draftCelebration } from '../../../utils/celebrationText';
import { DEFAULT_PHONE_COUNTRY_ISO, networkOfPhone, validatePhoneForCountry } from '../../../utils/phone';
import { DEFAULT_FIDELE_NAME, sanitizePersonNameInput } from '../../../utils/personName';

const paymentAction = (type) => ({
  type: 'SELECT_PAIEMENT',
  payload: { publicId: type.publicId, libelle: paymentModeLabel(type.mode, type.libelle), mode: type.mode },
});

/** Ce que comprend le total, en une phrase. */
function PriceLine({ fee }) {
  if (!fee) return null;
  const network = paymentModeLabel(fee.mode).replace('-', '\u2011');
  return (
    <p className="muted">
      {`Offrande ${formatCurrency(fee.montantFacture)}, frais ${formatCurrency(fee.montantFrais ?? 0)}. `}
      {fee.providerFeesPending
        ? 'SasPay, notre partenaire, ajoute les frais de la banque et vous montre le total avant de valider.'
        : `Sur la page de paiement, gardez ${network}.`}
    </p>
  );
}

/** Dernière étape : relire, laisser son numéro, payer. */
export default function SendStep({ onEdit }) {
  const { draft, dispatch, patch } = usePublicDemandeDraft();
  const speciale = draft.forfaitNature === 'SPECIALE';
  const fees = usePaymentFees(draft.forfaitMontant);
  const { data: types } = useTypePaiementsPublicQuery();
  const [picked, setPicked] = useState(
    // Repris du brouillon : un moyen qui n’est pas celui du numéro a été choisi à la main.
    () => Boolean(draft.typePaiementPublicId) && networkOfPhone(draft.telFidele) !== draft.typePaiementMode
  );

  // Le numéro dit le réseau : T-Money ou Flooz est proposé, sans remplacer un choix déjà fait.
  const network = picked ? '' : networkOfPhone(draft.telFidele);
  const guess = network && network !== draft.typePaiementMode
    ? types?.find((type) => type.mode === network && type.isActive !== false && !type.statusDel)
    : null;
  useEffect(() => {
    if (guess) dispatch(paymentAction(guess));
  }, [guess, dispatch]);

  // Réseau reconnu : une ligne suffit, la liste ne s’ouvre que sur « Changer ».
  const [listOpen, setListOpen] = useState(false);
  const hasPhone = Boolean(draft.telFidele && validatePhoneForCountry(draft.telCountryIso || DEFAULT_PHONE_COUNTRY_ISO, draft.telNational || '').ok);
  // Réseau inconnu, ou fermé aux paiements : il faut choisir.
  const mustChoose = hasPhone && !guess && (!networkOfPhone(draft.telFidele) || !draft.typePaiementPublicId);
  const showList = speciale || listOpen || mustChoose;
  const fee = fees?.[draft.typePaiementMode];
  const openList = () => {
    setListOpen(true);
    window.requestAnimationFrame(() => document.querySelector('[name="moyen-paiement"]:checked')?.focus());
  };

  const [more, setMore] = useState(Boolean(draft.nomFidele || draft.prenomFidele || draft.nomCoursier));

  return (
    <>
      <div className="recap">
        <div>
          <p>
            <strong>{draft.intention}</strong>
            <br />
            {draftCelebration(draft)}
            <br />
            {draft.paroisseNom}
          </p>
          <button type="button" className="text-button" onClick={onEdit}>Modifier</button>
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
        <EmailInput
          id="fd-email"
          required
          value={draft.emailFidele}
          onChange={(emailFidele) => patch({ emailFidele })}
          hint={speciale ? 'La paroisse vous répond à cette adresse.' : 'La confirmation du paiement y est envoyée.'}
        />
      </div>

      {!showList && hasPhone && draft.typePaiementPublicId ? (
        <section>
          <h2 className="step-subtitle">Paiement</h2>
          <p className="choice-line">
            <span>
              {[paymentModeLabel(draft.typePaiementMode), fee && !fee.providerFeesPending ? formatCurrency(fee.montantCharge) : ''].filter(Boolean).join(', ')}
            </span>
            <button type="button" className="text-button" onClick={openList} aria-label="Changer de moyen de paiement">
              Changer
            </button>
          </p>
        </section>
      ) : null}
      {showList ? (
        <PaymentChoice
          legend={speciale ? 'Comment souhaitez-vous payer ?' : 'Comment payer ?'}
          fees={fees}
          value={draft.typePaiementPublicId}
          onChange={(type) => { setPicked(true); dispatch(paymentAction(type)); }}
        />
      ) : null}

      <div role="status">
        {showList || hasPhone ? <PriceLine fee={fee} /> : null}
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
    </>
  );
}
