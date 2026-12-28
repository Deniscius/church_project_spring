import React, { useEffect, useRef, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import StepFrame from '../../components/public/demande/StepFrame';
import IntentionStep from '../../components/public/demande/IntentionStep';
import ParishStep from '../../components/public/demande/ParishStep';
import DayStep from '../../components/public/demande/DayStep';
import SendStep from '../../components/public/demande/SendStep';
import AppDialog from '../../components/ui/AppDialog';
import { usePublicDemandeDraft } from '../../contexts/publicDemandeDraft.context';
import { useHorairesByParishQuery, useParoissesPublicQuery } from '../../hooks/queries/usePublicReferentiel';
import { isMultiCelebrationForfait } from '../../constants/enums';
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
  validatePublicDemandeDraft,
  validatePublicDemandeStep,
} from '../../utils/publicDemandeValidation';

const TOTAL = 3;

function stepTitle(step, { choosingParish, multi, speciale, cash }) {
  if (step === 1) return 'Pour quelle intention ?';
  if (step === 2) {
    if (choosingParish) return 'Dans quelle paroisse ?';
    return multi ? 'À partir de quel jour ?' : 'Quel jour ?';
  }
  return speciale || cash ? 'Vérifiez, puis envoyez' : 'Vérifiez, puis payez';
}

export default function NewRequestPage() {
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const { draft, dispatch, patch, reset } = usePublicDemandeDraft();
  const [errors, setErrors] = useState([]);
  const [changingParish, setChangingParish] = useState(false);
  const [confirmReset, setConfirmReset] = useState(false);

  // L’étape est dans l’adresse : le bouton retour du téléphone revient à la question d’avant.
  const step = Math.min(
    Math.max(1, Number(params.get('etape')) || 1),
    lastReachableStep(draft)
  );
  const choosingParish = step === 2 && (changingParish || !draft.paroissePublicId);
  const multi = isMultiCelebrationForfait(draft.forfaitNombreCelebration);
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

  // Nouvelle question : on repart du haut, et le lecteur d’écran l’annonce.
  const view = `${step}-${choosingParish}`;
  const previousView = useRef(view);
  useEffect(() => {
    if (previousView.current === view) return;
    previousView.current = view;
    window.scrollTo(0, 0);
    document.querySelector('.step-title')?.focus({ preventScroll: true });
  }, [view]);

  const goTo = (next) => {
    setErrors([]);
    setChangingParish(false);
    setParams(next > 1 ? { etape: String(next) } : {});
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
      if (step === 1) document.getElementById('fd-intention')?.focus();
      if (step === 3 && !draft.telFidele) document.getElementById('fd-phone-national')?.focus();
      return;
    }
    // La paroisse de la dernière demande est reprise ; « Changer » reste à côté.
    const known = step === 1 && !draft.paroissePublicId ? lastParish() : null;
    if (known) dispatch({ type: 'SELECT_PAROISSE', payload: known });
    if (step < TOTAL) goTo(step + 1);
    else mutation.mutate(buildDemandeRequestBody(draft));
  };

  const chosen = step === 2 && draft.forfaitTarifPublicId && draft.dateDebut
    ? `${draftCelebration(draft)} · ${formatCurrency(draft.forfaitMontant)}`
    : '';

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
        title={stepTitle(step, { choosingParish, multi, speciale, cash: draft.typePaiementMode === 'ESPECES' })}
        onBack={step === 1 ? null : () => (
          changingParish && draft.paroissePublicId ? setChangingParish(false) : goTo(step - 1)
        )}
        errors={errors}
        note={chosen ? <p className="step-chosen" role="status">{chosen}</p> : null}
        actionLabel={actionLabel}
        onAction={next}
        busy={mutation.isPending || mutation.isSuccess}
        hideAction={choosingParish}
      >
        {step === 1 ? <IntentionStep invalid={errors.length > 0} /> : null}
        {choosingParish ? (
          <ParishStep
            onSelect={(parish) => {
              dispatch({ type: 'SELECT_PAROISSE', payload: { publicId: parish.publicId, nom: parish.nom } });
              setErrors([]);
              setChangingParish(false);
            }}
          />
        ) : null}
        {step === 2 && !choosingParish ? <DayStep onChangeParish={() => setChangingParish(true)} /> : null}
        {step === 3 ? <SendStep onEdit={goTo} onReset={() => setConfirmReset(true)} /> : null}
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
