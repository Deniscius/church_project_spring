import React, { useEffect, useRef, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import PageHeader from '../../components/ui/PageHeader';
import FormStepper from '../../components/ui/FormStepper';
import FormError from '../../components/ui/FormError';
import ApplicantForm from '../../components/public/ApplicantForm';
import CelebrationChoiceForm from '../../components/public/CelebrationChoiceForm';
import RequestSummaryCard from '../../components/public/RequestSummaryCard';
import ScheduleSelector from '../../components/public/ScheduleSelector';
import DatesSelector from '../../components/public/DatesSelector';
import PaymentTypeSelector from '../../components/public/PaymentTypeSelector';
import DemandeUserGuide from '../../components/public/DemandeUserGuide';
import TrackingSuccessDialog from '../../components/public/TrackingSuccessDialog';
import AppDialog from '../../components/ui/AppDialog';
import AppButton from '../../components/ui/AppButton';
import { usePublicDemandeDraft } from '../../contexts/publicDemandeDraft.context';
import { useToast } from '../../contexts/toast.context';
import { useScrollToError } from '../../hooks/useScrollToError';
import {
  buildDemandeRequestBody,
  persistDemandeCreationResult,
  validatePublicDemandeDraft,
  validatePublicDemandeStep,
} from '../../utils/publicDemandeValidation';
import { isMultiCelebrationForfait, WEEK_DAY_LABELS } from '../../constants/enums';
import { formatCurrency } from '../../utils/formatCurrency';
import { useHorairesByParishQuery, useParoissesPublicQuery } from '../../hooks/queries/usePublicReferentiel';
import { formatTime } from '../../utils/formatTime';
import { formatDateShort } from '../../utils/formatDate';
import { suggestCelebrationDateFromWeekday } from '../../utils/demandePrefill';
import { requestService } from '../../services/request.service';
import { normalizeFormErrors } from '../../utils/formErrors';
import { scrollElementIntoView } from '../../utils/scrollToError';

const STEPS = [
  { id: 'identity', label: 'Votre intention' },
  { id: 'celebration', label: 'Célébration' },
  { id: 'payment', label: 'Paiement' },
];

function nextActionLabel(step, pending) {
  if (pending) return 'Envoi…';
  if (step === 1) return 'Choisir la célébration';
  if (step === 2) return 'Choisir le paiement';
  return 'Confirmer ma demande';
}

export default function NewRequestPage() {
  const navigate = useNavigate();
  const toast = useToast();
  const [searchParams, setSearchParams] = useSearchParams();
  const { draft, patch, reset } = usePublicDemandeDraft();
  const multi = isMultiCelebrationForfait(draft.forfaitNombreCelebration);
  const [step, setStep] = useState(1);
  const [errors, setErrors] = useState([]);
  const [successResult, setSuccessResult] = useState(null);
  const errorRef = useScrollToError(errors.length ? errors.join('|') : null);
  const [confirmReset, setConfirmReset] = useState(false);
  const urlPrefillDone = useRef(false);

  // Le bandeau suffit : un toast masquerait les boutons sur mobile. Si les erreurs
  // n’ont pas changé, on ramène quand même la personne au bandeau.
  const showErrors = (messages) => {
    setErrors(messages);
    scrollElementIntoView(errorRef.current);
  };

  const urlParoisse = searchParams.get('paroisse') || '';
  const urlHoraire = searchParams.get('horaire') || '';
  const { data: paroisses = [] } = useParoissesPublicQuery();
  const { data: horaires = [] } = useHorairesByParishQuery(
    urlParoisse || draft.paroissePublicId || undefined
  );

  // Deep-link /demande?paroisse=&horaire= (et rattrapage si sessionStorage incomplet).
  useEffect(() => {
    if (urlPrefillDone.current) return;
    const paroisseId = urlParoisse || draft.paroissePublicId;
    if (!paroisseId || !paroisses.length) return;

    const parish = paroisses.find((p) => p.publicId === paroisseId);
    if (!parish) {
      if (urlParoisse) urlPrefillDone.current = true;
      return;
    }

    const horaireId = urlHoraire || draft.horairePublicId || '';
    const slot = horaireId
      ? (horaires || []).find((h) => h.publicId === horaireId)
      : null;

    // Attendre les horaires si un créneau est demandé.
    if (horaireId && !slot && (urlHoraire || !draft.horaireLibelle)) {
      return;
    }

    urlPrefillDone.current = true;
    const next = {
      paroissePublicId: parish.publicId,
      paroisseNom: parish.nom || draft.paroisseNom || '',
    };
    if (slot) {
      next.horairePublicId = slot.publicId;
      next.horaireLibelle = [
        formatTime(slot.heureCelebration),
        slot.libelle,
      ].filter(Boolean).join(' · ');
      next.horaireHeureCelebration = formatTime(slot.heureCelebration) || '';
      next.horaireJourSemaine = slot.jourSemaine || draft.horaireJourSemaine || '';
      next.prefillNatureHonoraire = slot.natureHonoraire || draft.prefillNatureHonoraire || '';
      next.prefillFromSchedule = true;
      if (!draft.dateDebut && next.horaireJourSemaine) {
        next.dateDebut = suggestCelebrationDateFromWeekday(
          next.horaireJourSemaine,
          draft.typeDemandeDelaiMinimumHeures ?? 24
        );
      }
    } else if (draft.prefillFromSchedule && !draft.dateDebut && draft.horaireJourSemaine) {
      next.dateDebut = suggestCelebrationDateFromWeekday(
        draft.horaireJourSemaine,
        draft.typeDemandeDelaiMinimumHeures ?? 24
      );
    }

    patch(next);
    if (urlParoisse || urlHoraire) {
      setSearchParams({}, { replace: true });
    }
  }, [
    paroisses,
    horaires,
    urlParoisse,
    urlHoraire,
    draft.paroissePublicId,
    draft.horairePublicId,
    draft.paroisseNom,
    draft.horaireLibelle,
    draft.horaireJourSemaine,
    draft.dateDebut,
    draft.prefillFromSchedule,
    draft.prefillNatureHonoraire,
    draft.typeDemandeDelaiMinimumHeures,
    patch,
    setSearchParams,
  ]);

  const goToConfirmation = (result) => {
    reset();
    navigate('/demande/confirmation', { replace: true, state: result });
  };

  const mutation = useMutation({
    mutationFn: (body) => requestService.create(body),
    onSuccess: (data) => {
      const result = {
        codeSuivie: data.codeSuivie,
        statutDemande: data.statutDemande,
        statutPaiement: data.statutPaiement,
        statutValidation: data.statutValidation,
        refFacture: data.refFacture,
        montant: data.montant,
      };
      persistDemandeCreationResult(result);
      setSuccessResult(result);
      toast.success('Demande enregistrée. Conservez votre code de suivi.');
    },
    onError: (err) => {
      showErrors(normalizeFormErrors(err));
    },
  });

  const submitDemande = () => {
    const { ok, errors: v } = validatePublicDemandeDraft(draft);
    if (!ok) {
      showErrors(v);
      return;
    }
    setErrors([]);
    mutation.mutate(buildDemandeRequestBody(draft));
  };

  const goNext = () => {
    if (mutation.isPending || successResult) return;
    const { ok, errors: v } = validatePublicDemandeStep(step, draft);
    if (!ok) {
      showErrors(v);
      return;
    }
    setErrors([]);
    if (step < STEPS.length) {
      setStep((s) => s + 1);
      window.scrollTo({ top: 0, behavior: 'smooth' });
      return;
    }
    submitDemande();
  };

  const goPrev = () => {
    if (mutation.isPending || successResult) return;
    setErrors([]);
    setStep((s) => Math.max(1, s - 1));
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  const resetForm = () => {
    if (mutation.isPending) return;
    setConfirmReset(false);
    reset();
    setStep(1);
    setErrors([]);
    setSuccessResult(null);
    toast.info('Formulaire réinitialisé.');
  };

  const amountLabel = draft.forfaitMontant != null
    ? formatCurrency(Number(draft.forfaitMontant))
    : null;

  const prefillBanner = draft.prefillFromSchedule
    ? [
      draft.paroisseNom,
      draft.horaireLibelle || draft.horaireHeureCelebration,
      draft.horaireJourSemaine
        ? (WEEK_DAY_LABELS[draft.horaireJourSemaine] || draft.horaireJourSemaine)
        : null,
      formatDateShort(draft.dateDebut),
      draft.typeDemandeLibelle,
      draft.forfaitLabel,
    ].filter(Boolean).join(' · ')
    : '';

  return (
    <div className="stack public-page demande-page">
      <PageHeader
        title="Faire une demande de messe"
        subtitle="Sans compte : indiquez l’intention, choisissez la célébration, puis le paiement."
      />

      {prefillBanner && step < 3 ? (
        <div className="demande-schedule-prefill" role="status">
          <strong>Créneau déjà sélectionné</strong>
          <p>{prefillBanner}</p>
          <small className="muted">
            Ce créneau est conservé pour votre demande. Pour changer de jour ou de formule,
            choisissez simplement un autre horaire.
          </small>
        </div>
      ) : null}

      <FormStepper
        steps={STEPS}
        currentStep={step}
        onStepClick={(n) => {
          if (mutation.isPending || successResult) return;
          if (n <= step) {
            setErrors([]);
            setStep(n);
          }
        }}
      />

      <DemandeUserGuide step={step} />

      <FormError error={errors} errorRef={errorRef} />

      <div className="grid-2 public-demande-layout">
        <div className="stack public-demande-main">
          {step === 1 ? <ApplicantForm /> : null}
          {step === 2 ? (
            <>
              <CelebrationChoiceForm />
              {multi ? (
                <DatesSelector />
              ) : (
                <>
                  <DatesSelector />
                  <ScheduleSelector />
                </>
              )}
            </>
          ) : null}
          {step === 3 ? (
            <>
              <PaymentTypeSelector />
              <div className="demande-summary-mobile">
                <RequestSummaryCard step={step} />
              </div>
              <p className="muted" style={{ margin: 0 }}>
                Vérifiez le résumé, puis confirmez. Votre code de suivi sera affiché immédiatement.
              </p>
            </>
          ) : null}
          <button
            type="button"
            className="demande-reset-link"
            onClick={() => setConfirmReset(true)}
            disabled={mutation.isPending || Boolean(successResult)}
          >
            Tout effacer et recommencer
          </button>
        </div>

        <aside className="stack public-demande-aside">
          <div className="demande-summary-desktop">
            <RequestSummaryCard step={step} />
          </div>

          <div className="demande-step-actions card">
            <div className="demande-step-actions-head">
              <strong>
                Étape {step}/{STEPS.length}
              </strong>
              <span className="muted">{STEPS[step - 1]?.label}</span>
              {amountLabel && step >= 2 ? (
                <span className="demande-step-amount">{amountLabel}</span>
              ) : null}
            </div>
            <div className="button-row public-step-actions">
              {step > 1 ? (
                <AppButton
                  type="button"
                  variant="secondary"
                  onClick={goPrev}
                  disabled={mutation.isPending || Boolean(successResult)}
                >
                  Retour
                </AppButton>
              ) : null}
              <AppButton
                type="button"
                onClick={goNext}
                loading={mutation.isPending}
                disabled={Boolean(successResult)}
              >
                {nextActionLabel(step, mutation.isPending)}
              </AppButton>
            </div>
          </div>
        </aside>
      </div>

      <AppDialog
        open={confirmReset}
        title="Effacer votre saisie ?"
        confirmLabel="Tout effacer"
        cancelLabel="Garder ma saisie"
        danger
        onConfirm={resetForm}
        onCancel={() => setConfirmReset(false)}
      >
        Votre intention et vos choix seront effacés. Vous reprendrez à la première étape.
      </AppDialog>

      <TrackingSuccessDialog
        open={Boolean(successResult?.codeSuivie)}
        codeSuivie={successResult?.codeSuivie}
        onClose={() => successResult && goToConfirmation(successResult)}
        onContinue={() => successResult && goToConfirmation(successResult)}
        onLeave={() => reset()}
      />
    </div>
  );
}
