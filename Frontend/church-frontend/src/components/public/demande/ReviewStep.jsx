import React from 'react';
import PaymentChoice from '../PaymentChoice';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { isMultiCelebrationForfait } from '../../../constants/enums';
import { isOnlineMode, paymentModeLabel } from '../../../constants/paymentModes';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatFideleName } from '../../../utils/personName';
import { draftCelebration } from '../../../utils/celebrationText';

function Line({ label, onEdit, children }) {
  return (
    <div className="review-line">
      <dt>{label}</dt>
      <dd>{children}</dd>
      {onEdit ? (
        <dd className="review-edit">
          <button type="button" className="text-button" onClick={onEdit} aria-label={`Modifier : ${label}`}>
            Modifier
          </button>
        </dd>
      ) : null}
    </div>
  );
}

export default function ReviewStep({ onEdit, onReset }) {
  const { draft, dispatch } = usePublicDemandeDraft();
  const speciale = draft.forfaitNature === 'SPECIALE';
  const online = isOnlineMode(draft.typePaiementMode);

  return (
    <>
      <dl className="review">
        <Line label="Intention" onEdit={() => onEdit(1)}>{draft.intention}</Line>
        <Line
          label={isMultiCelebrationForfait(draft.forfaitNombreCelebration) ? 'Messes' : 'Messe'}
          onEdit={() => onEdit(2)}
        >
          {draftCelebration(draft)}
          <br />
          {draft.paroisseNom}
        </Line>
        <Line label="Contact" onEdit={() => onEdit(3)}>
          {formatFideleName(draft.prenomFidele, draft.nomFidele)}
          <br />
          {draft.telFidele}
        </Line>
        <Line label="Offrande">{formatCurrency(draft.forfaitMontant)}</Line>
      </dl>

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

      <button type="button" className="text-button text-button--quiet" onClick={onReset}>
        Tout effacer et recommencer
      </button>
    </>
  );
}
