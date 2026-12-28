import React, { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import StepFrame from '../../../components/public/demande/StepFrame';
import IntentionField from '../../../components/public/demande/IntentionField';
import DayStep from '../../../components/public/demande/DayStep';
import AppInput from '../../../components/ui/AppInput';
import AppDialog from '../../../components/ui/AppDialog';
import PhoneField from '../../../components/ui/PhoneField';
import { PublicDemandeDraftProvider, usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { useTypePaiementsPublicQuery } from '../../../hooks/queries/usePublicReferentiel';
import { useInvalidateParishDemandes } from '../../../hooks/queries/useParishDemandes';
import { usePermissions } from '../../../hooks/usePermissions';
import { usePublicSite } from '../../../hooks/usePublicSite';
import { useTenant } from '../../../hooks/useTenant';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { paymentService } from '../../../services/payment.service';
import { requestService } from '../../../services/request.service';
import { draftCelebration } from '../../../utils/celebrationText';
import { formatCurrency } from '../../../utils/formatCurrency';
import { normalizeFormErrors } from '../../../utils/formErrors';
import { DEFAULT_FIDELE_NAME, sanitizePersonNameInput } from '../../../utils/personName';
import { DEFAULT_PHONE_COUNTRY_ISO } from '../../../utils/phone';
import {
  buildDemandeRequestBody,
  validateContact,
  validateIntention,
  validatePublicDemandeDraft,
} from '../../../utils/publicDemandeValidation';
import '../../../styles/public.css';

function CounterRequest() {
  const navigate = useNavigate();
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const { draft, dispatch, patch } = usePublicDemandeDraft();
  const { data: paymentTypes, isError: typesFailed, refetch } = useTypePaiementsPublicQuery();
  const invalidate = useInvalidateParishDemandes();
  // Un message d’erreur ne vaut que pour la saisie vérifiée : il disparaît dès qu’elle change.
  const [checked, setChecked] = useState({ draft: null, errors: [] });
  const errors = checked.draft === draft ? checked.errors : [];
  const setErrors = (list) => setChecked({ draft, errors: list });
  const [confirming, setConfirming] = useState(false);

  usePublicSite();

  useEffect(() => {
    dispatch({ type: 'SELECT_PAROISSE', payload: { publicId: activeParish.id, nom: activeParish.name } });
  }, [activeParish.id, activeParish.name, dispatch]);

  const speciale = draft.forfaitNature === 'SPECIALE';
  // Une messe spéciale se paie une fois acceptée.
  const collects = has(PERMISSIONS.PAYMENT_MANAGE) && !speciale;
  const amount = formatCurrency(draft.forfaitMontant);
  const cash = paymentTypes?.find((type) => type.mode === 'ESPECES');
  const complete = { ...draft, typePaiementPublicId: cash?.publicId || '', typePaiementMode: 'ESPECES' };
  const chosen = draft.forfaitTarifPublicId && draft.dateDebut ? draftCelebration(draft) : '';

  const mutation = useMutation({
    mutationFn: async () => {
      const created = await requestService.createAtParish(buildDemandeRequestBody(complete));
      let info = 'Demande enregistrée. La paroisse doit l’accepter avant le paiement.';
      if (!speciale) info = 'Demande enregistrée. Elle reste à payer.';
      if (collects) {
        try {
          await paymentService.encaisserCaisse(created.publicId);
          info = `Demande enregistrée et payée : ${amount} en espèces. Vous pouvez imprimer le reçu.`;
        } catch {
          // La demande existe déjà : la refaire la créerait en double.
          info = 'Demande enregistrée, mais le paiement n’a pas pu être noté. Utilisez le bouton d’encaissement ci-dessous.';
        }
      }
      return { id: created.publicId, info };
    },
    onSuccess: ({ id, info }) => {
      invalidate(activeParish.id);
      navigate(`${ROUTES.REQUESTS}/${id}`, { replace: true, state: { info } });
    },
    onError: (error) => setErrors(normalizeFormErrors(error)),
    onSettled: () => setConfirming(false),
  });

  const submit = () => {
    if (mutation.isPending || mutation.isSuccess) return;
    if (!cash) {
      if (typesFailed) refetch();
      setErrors(['Les paiements ne sont pas encore chargés. Réessayez dans un instant.']);
      return;
    }
    const check = validatePublicDemandeDraft(complete);
    setErrors(check.errors);
    if (!check.ok) {
      if (!validateIntention(complete).ok) document.getElementById('fd-intention')?.focus();
      else if (!validateContact(complete).ok) {
        document.getElementById(draft.telFidele ? 'fd-email' : 'fd-phone-national')?.focus();
      } else document.querySelector('.step-day')?.scrollIntoView();
      return;
    }
    if (collects) setConfirming(true);
    else mutation.mutate();
  };

  let actionLabel = 'Enregistrer la demande';
  if (collects) actionLabel = chosen ? `Encaisser ${amount}` : 'Enregistrer et encaisser';
  if (mutation.isPending) actionLabel = 'Enregistrement…';

  return (
    <div className="site">
      <a className="skip-link" href="#contenu-principal">Aller au contenu</a>
      <StepFrame
        wide
        title="Nouvelle demande"
        place={activeParish.name}
        backTo={ROUTES.REQUESTS}
        errors={errors}
        note={chosen ? <p className="step-chosen" role="status">{chosen} · {amount}</p> : null}
        actionLabel={actionLabel}
        onAction={submit}
        busy={mutation.isPending || mutation.isSuccess}
      >
        <div className="counter">
          <div className="counter-person">
            <IntentionField label="Intention" invalid={errors.length > 0 && !validateIntention(draft).ok} />
            <div className="step-fields">
              <div className="form-field">
                <label htmlFor="fd-nom">Nom du fidèle <span className="optional">(facultatif)</span></label>
                <AppInput
                  id="fd-nom"
                  autoComplete="off"
                  aria-describedby="fd-nom-aide"
                  value={draft.nomFidele}
                  onChange={(event) => patch({ nomFidele: sanitizePersonNameInput(event.target.value) })}
                />
                <small id="fd-nom-aide" className="muted">Sans nom, on lira « {DEFAULT_FIDELE_NAME} ».</small>
              </div>
              <div className="form-field">
                <label htmlFor="fd-phone-national">Téléphone du fidèle</label>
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
              {speciale ? (
                <div className="form-field">
                  <label htmlFor="fd-email">E-mail du fidèle</label>
                  <AppInput
                    id="fd-email"
                    type="email"
                    autoComplete="off"
                    maxLength={150}
                    required
                    aria-describedby="fd-email-aide"
                    value={draft.emailFidele}
                    onChange={(event) => patch({ emailFidele: event.target.value })}
                  />
                  <small id="fd-email-aide" className="muted">La réponse de la paroisse y est envoyée.</small>
                </div>
              ) : null}
            </div>
          </div>
          <div>{draft.paroissePublicId ? <DayStep /> : null}</div>
        </div>
      </StepFrame>

      <AppDialog
        open={confirming}
        title={`Encaisser ${amount} en espèces ?`}
        confirmLabel="Oui, encaisser"
        cancelLabel="Revenir"
        busy={mutation.isPending}
        onConfirm={() => mutation.mutate()}
        onCancel={() => setConfirming(false)}
      >
        {draft.intention}
        <br />
        {chosen}
      </AppDialog>
    </div>
  );
}

/** Le fidèle est au secrétariat : on saisit sa demande et on reçoit les espèces. */
export default function CounterRequestPage() {
  return (
    <PublicDemandeDraftProvider persist={false}>
      <CounterRequest />
    </PublicDemandeDraftProvider>
  );
}
