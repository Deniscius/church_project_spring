import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import AppButton from '../../components/ui/AppButton';
import CopyCode from '../../components/public/CopyCode';
import LoadState from '../../components/public/LoadState';
import ReceiptPreviewButton from '../../components/ui/ReceiptPreviewButton';
import { isOnlineMode, paymentModeLabel } from '../../constants/paymentModes';
import { requestService } from '../../services/request.service';
import { celebrationsOf } from '../../utils/celebrationText';
import { formatCurrency } from '../../utils/formatCurrency';
import { formatJour, majuscule } from '../../utils/formatDate';
import { formatHeure } from '../../utils/formatTime';
import { parishTodayIso } from '../../utils/parishCalendar';
import { getTrackingCode, goToPayment, setTrackingCode } from '../../utils/sensitiveNav';

const DAY = 86_400_000;

/** « aujourd’hui », « demain », « vendredi », puis la date complète. */
function whenLabel(iso) {
  const days = Math.round((Date.parse(iso) - Date.parse(parishTodayIso())) / DAY);
  if (days === 0) return 'aujourd’hui';
  if (days === 1) return 'demain';
  if (days < 7) return formatJour(iso).split(' ')[0];
  return `le ${formatJour(iso)}`;
}

function headline(demande, slots, next) {
  const several = slots.length > 1;
  if (demande.statutDemande === 'REJETEE') return 'La paroisse n’a pas accepté cette demande';
  if (demande.statutDemande === 'ANNULEE') return 'Cette demande est annulée';
  if (demande.validationRequise && demande.statutValidation === 'EN_ATTENTE') return 'La paroisse étudie votre demande';
  if (next) {
    // Pas encore payée : la date est prévue, pas acquise.
    const verb = demande.statutPaiement === 'PAYE' ? 'est' : 'est prévue';
    return `Votre ${several ? 'prochaine ' : ''}messe ${verb} ${whenLabel(next.date)}`;
  }
  if (slots.length && slots.every((slot) => slot.celebre)) {
    return several ? 'Vos messes ont été célébrées' : 'Votre messe a été célébrée';
  }
  return several ? 'Les dates de vos messes sont passées' : 'La date de votre messe est passée';
}

function timeline(demande, slots) {
  const paid = demande.statutPaiement === 'PAYE';
  const pending = demande.statutPaiement === 'EN_ATTENTE';
  const online = isOnlineMode(demande.modePaiement);
  const mode = paymentModeLabel(demande.modePaiement, demande.typePaiementLibelle);
  const amount = formatCurrency(demande.montant);
  const done = slots.filter((slot) => slot.celebre).length;

  let paymentDetail = `${amount}, ${online ? 'en ligne' : 'au secrétariat'}`;
  if (paid) paymentDetail = `${amount}, ${mode.replace(/^(Carte|En)/, (word) => word.toLowerCase())}`;
  if (pending && online) paymentDetail = `${amount}, en cours de vérification`;

  const steps = [
    { label: 'Demande reçue', detail: majuscule(formatJour(demande.createdAt)), done: true },
  ];
  const payment = { label: paid ? 'Payée' : 'À payer', detail: paymentDetail, done: paid };
  const accepted = demande.statutValidation === 'VALIDEE';
  const acceptance = {
    label: accepted ? 'Acceptée par la paroisse' : 'Réponse de la paroisse',
    detail: accepted ? '' : 'La paroisse étudie votre demande',
    done: accepted,
  };
  // Seule une messe spéciale attend une réponse, et elle vient avant le paiement.
  if (demande.validationRequise) steps.push(acceptance);
  steps.push(payment);
  steps.push({
    label: slots.length > 1 ? 'Messes célébrées' : 'Messe célébrée',
    detail: slots.length > 1
      ? `${done} sur ${slots.length}`
      : `${done ? 'Le' : 'Prévue'} ${formatJour(slots[0]?.date)}`,
    done: slots.length > 0 && done === slots.length,
  });
  return steps;
}

export default function TrackingResultPage() {
  const navigate = useNavigate();
  const [code] = useState(() => {
    // Ancienne adresse ?code=… : le code est repris, puis retiré de la barre d’adresse.
    const legacy = new URLSearchParams(window.location.search).get('code');
    return legacy ? setTrackingCode(legacy) : getTrackingCode();
  });
  const [attempt, setAttempt] = useState(0);
  const [state, setState] = useState({ loading: Boolean(code), demande: null, error: '' });

  useEffect(() => {
    if (window.location.search) window.history.replaceState(window.history.state, '', window.location.pathname);
  }, []);

  useEffect(() => {
    if (!code) return undefined;
    const controller = new AbortController();
    requestService.getByTrackingCode(code, { signal: controller.signal })
      .then((demande) => {
        if (!controller.signal.aborted) setState({ loading: false, demande, error: '' });
      })
      .catch((error) => {
        if (controller.signal.aborted) return;
        setState({ loading: false, demande: null, error: error instanceof Error ? error.message : 'Demande introuvable.' });
      });
    return () => controller.abort();
  }, [code, attempt]);

  const retry = () => {
    setState({ loading: true, demande: null, error: '' });
    setAttempt((n) => n + 1);
  };

  const { demande } = state;

  if (!demande) {
    return (
      <div className="site-width page page--narrow">
        <h1>Votre demande</h1>
        {code ? (
          <LoadState loading={state.loading} message={state.error} onRetry={retry} />
        ) : (
          <p>Cherchez-la d’abord avec votre téléphone ou votre code.</p>
        )}
        {state.loading ? null : <Link className="text-button" to="/suivi">Chercher une demande</Link>}
      </div>
    );
  }

  const slots = celebrationsOf(demande);
  const closed = ['REJETEE', 'ANNULEE'].includes(demande.statutDemande);
  const next = slots.find((slot) => slot.date >= parishTodayIso() && !slot.celebre);
  const shown = next || slots[0];
  const paid = demande.statutPaiement === 'PAYE';
  const canPay = !paid && !closed && demande.paiementDisponible !== false;
  // Pour une messe spéciale en attente, la frise dit déjà ce qui manque.
  const waiting = demande.validationRequise && demande.statutValidation === 'EN_ATTENTE';
  const blocked = !paid && !closed && !waiting ? demande.paiementIndisponibleMotif : '';

  return (
    <div className="site-width page page--narrow">
      <h1>{headline(demande, slots, next)}</h1>
      {shown ? (
        <p className="page-lead">
          {[
            // Le titre donne déjà la date quand elle est lointaine.
            next && !waiting && whenLabel(next.date).startsWith('le ') ? '' : majuscule(formatJour(shown.date)),
            formatHeure(shown.heure),
            demande.paroisseNom,
          ].filter(Boolean).join(', ')}
        </p>
      ) : null}
      <p className="tracking-intention">{demande.intention}</p>

      {closed ? null : (
        <ol className="timeline">
          {timeline(demande, slots).map((item) => (
            <li key={item.label} className={item.done ? 'is-done' : ''}>
              <span className="timeline-mark" aria-hidden="true">
                {item.done ? (
                  <svg width="13" height="13" viewBox="0 0 14 14" fill="none">
                    <path d="M2 7l4 4 6-8" stroke="currentColor" strokeWidth="2.6" />
                  </svg>
                ) : null}
              </span>
              <div>
                <strong>{item.label}</strong>
                <span className="sr-only">{item.done ? ', fait' : ', pas encore'}</span>
                {item.detail ? <p className="muted">{item.detail}</p> : null}
              </div>
            </li>
          ))}
        </ol>
      )}

      {slots.length > 1 ? (
        <details className="tracking-dates">
          <summary>Voir les {slots.length} messes</summary>
          <ul>
            {slots.map((slot) => (
              <li key={slot.date}>
                <span>{majuscule(formatJour(slot.date))}, {formatHeure(slot.heure)}</span>
                {slot.celebre ? <span className="muted">célébrée</span> : null}
              </li>
            ))}
          </ul>
        </details>
      ) : null}

      <CopyCode code={demande.codeSuivie || code} />
      {blocked ? <p className="notice">{blocked}</p> : null}

      <div className="page-actions">
        {canPay ? (
          <AppButton onClick={() => goToPayment(navigate, demande.codeSuivie || code)}>
            {isOnlineMode(demande.modePaiement) ? 'Payer en ligne' : 'Payer en ligne plutôt'}
          </AppButton>
        ) : null}
        <ReceiptPreviewButton
          codeSuivie={demande.codeSuivie || code}
          variant={canPay ? 'secondary' : 'primary'}
          label={paid ? 'Télécharger le reçu' : 'Voir le récapitulatif'}
        />
      </div>
    </div>
  );
}
