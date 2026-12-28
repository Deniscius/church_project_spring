import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import ChurchArt from '../../components/public/ChurchArt';
import CopyCode from '../../components/public/CopyCode';
import AppButton from '../../components/ui/AppButton';
import ReceiptPreviewButton from '../../components/ui/ReceiptPreviewButton';
import { isOnlineMode } from '../../constants/paymentModes';
import { requestService } from '../../services/request.service';
import { celebrationsOf, demandeCelebration } from '../../utils/celebrationText';
import { formatCurrency } from '../../utils/formatCurrency';
import { goToPayment, goToTrackingResult } from '../../utils/sensitiveNav';
import { readDemandeCreationResult } from '../../utils/publicDemandeValidation';

/** Titre et suite, selon ce qui est vraiment fait. */
function outcome(demande) {
  const several = celebrationsOf(demande).length > 1;
  if (demande.statutPaiement === 'PAYE') {
    return { title: several ? 'C’est payé. Vos messes sont inscrites.' : 'C’est payé. Votre messe est inscrite.', paid: true };
  }
  if (demande.validationRequise && demande.statutValidation === 'EN_ATTENTE') {
    return {
      title: 'C’est envoyé. La paroisse va vous répondre.',
      next: 'Si elle accepte, vous pourrez payer depuis « Retrouver ma demande ».',
    };
  }
  if (isOnlineMode(demande.modePaiement)) {
    return { title: 'C’est noté. Il reste à payer.', pay: true };
  }
  return {
    title: 'C’est noté. Il reste à payer au secrétariat.',
    next: `Apportez ${formatCurrency(demande.montant)} et ce code avant la messe.`,
  };
}

export default function RequestConfirmationPage() {
  const navigate = useNavigate();
  const [result] = useState(readDemandeCreationResult);
  const [demande, setDemande] = useState(null);
  const code = result?.codeSuivie;

  // Le détail complète le reçu ; sans réseau, le code reste affiché.
  useEffect(() => {
    if (!code) return undefined;
    const controller = new AbortController();
    requestService.getByTrackingCode(code, { signal: controller.signal })
      .then((data) => { if (!controller.signal.aborted) setDemande(data); })
      .catch(() => {});
    return () => controller.abort();
  }, [code]);

  if (!code) {
    return (
      <div className="site-width done done--empty">
        <h1>Aucune demande à afficher</h1>
        <p>Cherchez-la avec votre téléphone ou votre code.</p>
        <Link className="btn btn-gold" to="/suivi">Retrouver ma demande</Link>
      </div>
    );
  }

  const state = outcome({ ...result, ...demande });

  return (
    <div className="site-width done">
      <h1>{state.title.split(/(?<=\.) /).map((phrase) => <span key={phrase}>{phrase}</span>)}</h1>
      <div className="done-ticket">
        <ChurchArt roofOnly />
        <div className="done-paper">
          {demande ? (
            <>
              <p className="done-when">{demandeCelebration(demande)}</p>
              <p>
                {demande.paroisseNom}
                <br />
                {demande.intention}
              </p>
            </>
          ) : null}
          <CopyCode code={code} label="Code à garder" />
        </div>
      </div>
      <div className="done-actions">
        {state.next ? <p>{state.next}</p> : null}
        {state.pay ? (
          <AppButton className="btn-gold" onClick={() => goToPayment(navigate, code)}>Payer maintenant</AppButton>
        ) : (
          <ReceiptPreviewButton
            codeSuivie={code}
            className="btn-gold"
            label={state.paid ? 'Télécharger le reçu' : 'Voir le récapitulatif'}
          />
        )}
        <button type="button" className="text-button" onClick={() => goToTrackingResult(navigate, code)}>
          Suivre ma demande
        </button>
      </div>
    </div>
  );
}
