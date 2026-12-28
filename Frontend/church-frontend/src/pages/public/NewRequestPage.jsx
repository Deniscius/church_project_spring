import React, { useEffect, useRef, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import StepFrame from '../../components/public/demande/StepFrame';
import IntentionField from '../../components/public/demande/IntentionField';
import ParishStep from '../../components/public/demande/ParishStep';
import DayStep from '../../components/public/demande/DayStep';
import SendStep from '../../components/public/demande/SendStep';
import Chevron from '../../components/ui/Chevron';
import AppDialog from '../../components/ui/AppDialog';
import { usePublicDemandeDraft } from '../../contexts/publicDemandeDraft.context';
import { lowestTotal, usePaymentFees } from '../../hooks/queries/usePaymentFees';
import { useHorairesByParishQuery, useParoissesPublicQuery } from '../../hooks/queries/usePublicReferentiel';
import { isOnlineMode } from '../../constants/paymentModes';
import { requestService } from '../../services/request.service';
import { draftCelebration } from '../../utils/celebrationText';
import { lastParish, rememberParish } from '../../utils/lastParish';
import { suggestCelebrationDateFromWeekday } from '../../utils/demandePrefill';
import { formatCurrency } from '../../utils/formatCurrency';
import { normalizeFormErrors } from '../../utils/formErrors';
import { goToPayment } from '../../utils/sensitiveNav';
import {
  buildDemandeRequestBody,
  lastReachableStep,
  persistDemandeCreationResult,
  validateIntention,
  validatePublicDemandeDraft,
  validatePublicDemandeStep,
} from '../../utils/publicDemandeValidation';

const TOTAL = 2;

function stepTitle(step, { choosingParish, pay }) {
  if (choosingParish) return 'Dans quelle paroisse ?';
  if (step === 1) return 'Demander une messe';
  return pay ? 'Vérifiez, puis payez' : 'Vérifiez, puis envoyez';
}

export default function NewRequestPage() {
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const { draft, dispatch, patch, reset } = usePublicDemandeDraft();
  // Un message d’erreur ne vaut que pour la saisie vérifiée : il disparaît dès qu’elle change.
  const [checked, setChecked] = useState({ draft: null, errors: [] });
  const errors = checked.draft === draft ? checked.errors : [];
  const setErrors = (list) => setChecked({ draft, errors: list });
  const [confirmReset, setConfirmReset] = useState(false);

  // L’étape est dans l’adresse : le bouton retour du téléphone revient à la question d’avant.
  const step = Math.min(
    Math.max(1, Number(params.get('etape')) || 1),
    lastReachableStep(draft)
  );
  const choosingParish = params.get('choix') === 'paroisse';
  const speciale = draft.forfaitNature === 'SPECIALE';
  const online = isOnlineMode(draft.typePaiementMode);

  /* Lien direct /demande?paroisse=…&horaire=… : rempli une fois, puis retiré de l’adresse. */
  const urlParoisse = params.get('paroisse') || '';
  const urlHoraire = params.get('horaire') || '';
  const { data: paroisses } = useParoissesPublicQuery({ enabled: Boolean(urlParoisse) });
  const { data: urlHoraires } = useHorairesByParishQuery(urlHoraire ? urlParoisse : '');
  useEffect(() => {
    if (!urlParoisse || !paroisses || (urlHoraire && !urlHoraires)) return;
    const parish = paroisses.find((p) => p.publicId === urlParoisse);
    if (parish) {
      dispatch({ type: 'SELECT_PAROISSE', payload: { publicId: parish.publicId, nom: parish.nom } });
      const slot = urlHoraires?.find((h) => h.publicId === urlHoraire);
      if (slot) {
        patch({
          dateDebut: slot.dateSpecifique || suggestCelebrationDateFromWeekday(slot.jourSemaine),
          horairePublicId: slot.publicId,
          horaireHeureCelebration: slot.heureCelebration || '',
          horaireJourSemaine: slot.jourSemaine || '',
          prefillNatureHonoraire: slot.natureHonoraire || '',
          prefillFromSchedule: true,
        });
      }
    }
    setParams({}, { replace: true });
  }, [urlParoisse, urlHoraire, paroisses, urlHoraires, dispatch, patch, setParams]);

  // La paroisse de la dernière demande est reprise ; « Changer » reste à côté.
  const hasParish = Boolean(draft.paroissePublicId || urlParoisse);
  useEffect(() => {
    const known = hasParish ? null : lastParish();
    if (known) dispatch({ type: 'SELECT_PAROISSE', payload: known });
  }, [hasParish, dispatch]);

  // Nouvel écran : on repart du haut, ou de la partie à compléter, et le lecteur d’écran l’annonce.
  const target = useRef('');
  const view = `${step}-${choosingParish}`;
  const previousView = useRef(view);
  useEffect(() => {
    if (previousView.current === view) return;
    previousView.current = view;
    window.scrollTo(0, 0);
    document.querySelector('.step-title')?.focus({ preventScroll: true });
    const id = target.current;
    target.current = '';
    // Après le navigateur, qui remet lui-même la page en haut lors d’un retour.
    if (id) window.setTimeout(() => document.getElementById(id)?.scrollIntoView(), 60);
  }, [view]);

  const goTo = (next) => {
    setErrors([]);
    setParams(next > 1 ? { etape: String(next) } : {});
  };
  const chooseParish = () => {
    setErrors([]);
    setParams({ choix: 'paroisse' });
  };
  // Retour par l’historique, pour que le bouton du téléphone garde le bon ordre.
  const leaveParish = () => {
    if (window.history.state?.idx > 0) navigate(-1);
    else setParams({}, { replace: true });
  };
  const edit = (id) => {
    target.current = id;
    goTo(1);
  };

  const mutation = useMutation({
    mutationFn: (body) => requestService.create(body),
    onSuccess: (data) => {
      rememberParish({ publicId: draft.paroissePublicId, nom: draft.paroisseNom });
      const result = {
        codeSuivie: data.codeSuivie,
        statutDemande: data.statutDemande,
        statutPaiement: data.statutPaiement,
        statutValidation: data.statutValidation,
        montant: data.montant,
        modePaiement: draft.typePaiementMode,
        validationRequise: speciale,
      };
      persistDemandeCreationResult(result);
      if (online && !speciale) {
        goToPayment(navigate, data.codeSuivie, { replace: true });
      } else {
        navigate('/demande/confirmation', { replace: true });
      }
      reset();
    },
    onError: (error) => setErrors(normalizeFormErrors(error)),
  });

  const next = () => {
    if (mutation.isPending || mutation.isSuccess) return;
    const check = step < TOTAL ? validatePublicDemandeStep(step, draft) : validatePublicDemandeDraft(draft);
    setErrors(check.errors);
    if (!check.ok) {
      if (step === 2) {
        if (!draft.telFidele) document.getElementById('fd-phone-national')?.focus();
      } else if (!validateIntention(draft).ok) document.getElementById('fd-intention')?.focus();
      else if (!draft.paroissePublicId) chooseParish();
      else document.querySelector('.step-day')?.scrollIntoView();
      return;
    }
    if (step < TOTAL) goTo(step + 1);
    else mutation.mutate(buildDemandeRequestBody(draft));
  };

  const chosen = step === 1 && draft.forfaitTarifPublicId && draft.dateDebut
    ? draftCelebration(draft)
    : '';
  const fees = usePaymentFees(chosen || step === TOTAL ? draft.forfaitMontant : 0);
  const total = lowestTotal(fees);
  const price = total
    ? `${total.same ? '' : 'À partir de '}${formatCurrency(total.amount)}, frais compris`
    : `${formatCurrency(draft.forfaitMontant)}, plus les frais de paiement`;

  let actionLabel = 'Continuer';
  if (step === TOTAL) {
    actionLabel = online && !speciale ? 'Continuer vers le paiement' : 'Envoyer ma demande';
    if (mutation.isPending) actionLabel = 'Envoi…';
  }

  return (
    <>
      <StepFrame
        step={step}
        total={TOTAL}
        title={stepTitle(step, { choosingParish, pay: online && !speciale })}
        onBack={choosingParish ? leaveParish : (step > 1 && (() => goTo(1))) || null}
        errors={errors}
        note={chosen ? <p className="step-chosen" role="status">{chosen}<br />{price}</p> : null}
        actionLabel={actionLabel}
        onAction={next}
        busy={mutation.isPending || mutation.isSuccess}
        hideAction={choosingParish}
      >
        {choosingParish ? (
          <ParishStep
            onSelect={(parish) => {
              dispatch({ type: 'SELECT_PAROISSE', payload: { publicId: parish.publicId, nom: parish.nom } });
              target.current = 'fd-messe';
              leaveParish();
            }}
          />
        ) : null}
        {step === 1 && !choosingParish ? (
          <>
            <IntentionField invalid={errors.length > 0 && !validateIntention(draft).ok} />
            <div id="fd-messe" className={draft.paroissePublicId ? 'has-parish' : undefined}>
              {draft.paroissePublicId ? <DayStep onChangeParish={chooseParish} /> : (
                <section>
                  <h2>Votre paroisse</h2>
                  <button type="button" className="line-link" onClick={chooseParish}>
                    <span>Choisir la paroisse</span>
                    <Chevron />
                  </button>
                </section>
              )}
            </div>
          </>
        ) : null}
        {step === 2 && !choosingParish ? <SendStep onEdit={edit} onReset={() => setConfirmReset(true)} /> : null}
      </StepFrame>

      <AppDialog
        open={confirmReset}
        title="Effacer votre saisie ?"
        confirmLabel="Tout effacer"
        cancelLabel="Garder ma saisie"
        danger
        onConfirm={() => {
          setConfirmReset(false);
          reset();
          goTo(1);
        }}
        onCancel={() => setConfirmReset(false)}
      >
        Votre intention et vos choix seront effacés. Vous reprendrez à la première question.
      </AppDialog>
    </>
  );
}
