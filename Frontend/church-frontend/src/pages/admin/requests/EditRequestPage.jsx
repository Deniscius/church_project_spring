import React, { useEffect, useState } from 'react';
import { Navigate, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery } from '@tanstack/react-query';
import DayStep from '../../../components/public/demande/DayStep';
import StepFrame from '../../../components/public/demande/StepFrame';
import LoadError from '../../../components/ui/LoadError';
import { ROUTES } from '../../../constants/routes';
import { PublicDemandeDraftProvider, usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { useInvalidateParishDemandes } from '../../../hooks/queries/useParishDemandes';
import { usePublicSite } from '../../../hooks/usePublicSite';
import { useTenant } from '../../../hooks/useTenant';
import { requestService } from '../../../services/request.service';
import { demandeCelebration, draftCelebration } from '../../../utils/celebrationText';
import { formatCurrency } from '../../../utils/formatCurrency';
import { normalizeFormErrors } from '../../../utils/formErrors';
import { formatFideleName } from '../../../utils/personName';
import { buildDemandeRequestBody } from '../../../utils/publicDemandeValidation';
import '../../../styles/public.css';

function ChangeDay({ demande }) {
  const navigate = useNavigate();
  const { activeParish } = useTenant();
  const { draft, dispatch, patch } = usePublicDemandeDraft();
  const invalidate = useInvalidateParishDemandes();
  const [errors, setErrors] = useState([]);
  const back = `${ROUTES.REQUESTS}/${demande.publicId}`;

  usePublicSite();

  // On part de la même demande et du même tarif ; seul le jour reste à choisir.
  useEffect(() => {
    dispatch({ type: 'SELECT_PAROISSE', payload: { publicId: demande.paroissePublicId, nom: demande.paroisseNom } });
    patch({
      typeDemandePublicId: demande.typeDemandePublicId,
      forfaitTarifPublicId: demande.forfaitTarifPublicId,
      demandeSpeciale: demande.natureForfait === 'SPECIALE',
    });
  }, [demande, dispatch, patch]);

  const chosen = draft.forfaitTarifPublicId && draft.dateDebut ? draftCelebration(draft) : '';
  const amount = Number(draft.forfaitMontant) || 0;
  const priceChanges = chosen && amount !== Number(demande.montant);

  const mutation = useMutation({
    mutationFn: () => requestService.update(demande.publicId, {
      ...buildDemandeRequestBody(draft),
      intention: demande.intention,
      nomFidele: demande.nomFidele || null,
      prenomFidele: demande.prenomFidele || null,
      telFidele: demande.telFidele,
      emailFidele: demande.emailFidele || null,
      nomCoursier: demande.nomCoursier || null,
      typePaiementPublicId: demande.typePaiementPublicId,
      userPublicId: demande.userPublicId || null,
    }),
    onSuccess: () => {
      invalidate(activeParish.id);
      navigate(back, { replace: true, state: { info: `Messe déplacée : ${chosen}.` } });
    },
    onError: (failure) => setErrors(normalizeFormErrors(failure)),
  });

  const submit = () => {
    if (mutation.isPending) return;
    if (!chosen) {
      setErrors(['Choisissez le nouveau jour et l’heure de la messe.']);
      return;
    }
    setErrors([]);
    mutation.mutate();
  };

  return (
    <div className="site">
      <a className="skip-link" href="#contenu-principal">Aller au contenu</a>
      <StepFrame
        title="Changer le jour"
        place={formatFideleName(demande.prenomFidele, demande.nomFidele)}
        backTo={back}
        errors={chosen && errors[0]?.startsWith('Choisissez') ? [] : errors}
        note={chosen ? (
          <p className="step-chosen" role="status">
            {chosen}{priceChanges ? ` · ${formatCurrency(amount)} au lieu de ${formatCurrency(demande.montant)}` : ''}
          </p>
        ) : null}
        actionLabel={mutation.isPending ? 'Enregistrement…' : 'Enregistrer le nouveau jour'}
        onAction={submit}
        busy={mutation.isPending}
      >
        <p>{demande.intention}<br />Prévu : {demandeCelebration(demande) || 'à fixer'}</p>
        {draft.paroissePublicId ? <DayStep /> : null}
      </StepFrame>
    </div>
  );
}

/** Déplacer une demande pas encore payée, avec le même choix de messe que le fidèle. */
export default function EditRequestPage() {
  const { id } = useParams();
  const query = useQuery({ queryKey: ['demande', id, 'modifier'], queryFn: () => requestService.getById(id), staleTime: 0, gcTime: 0 });
  if (query.isLoading) return <p className="muted">Chargement…</p>;
  if (query.error) return <LoadError onRetry={query.refetch}>Impossible d’afficher cette demande.</LoadError>;
  const demande = query.data;
  const movable = !demande.statusDel && ['EN_ATTENTE', 'VALIDEE'].includes(demande.statutDemande)
    && !['PAYE', 'EN_ATTENTE'].includes(demande.statutPaiement);
  if (!movable) return <Navigate to={`${ROUTES.REQUESTS}/${id}`} replace />;
  return (
    <PublicDemandeDraftProvider persist={false}>
      <ChangeDay demande={demande} />
    </PublicDemandeDraftProvider>
  );
}
