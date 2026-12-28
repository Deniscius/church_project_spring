import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import AppButton from '../../components/ui/AppButton';
import CopyCode from '../../components/public/CopyCode';
import LoadState from '../../components/public/LoadState';
import EmailInput from '../../components/ui/EmailInput';
import PaymentChoice from '../../components/public/PaymentChoice';
import PaymentFeeBreakdown from '../../components/public/PaymentFeeBreakdown';
import { usePaymentFees } from '../../hooks/queries/usePaymentFees';
import { isOnlineMode } from '../../constants/paymentModes';
import { paymentService } from '../../services/payment.service';
import { requestService } from '../../services/request.service';
import { demandeCelebration } from '../../utils/celebrationText';
import { formatCurrency } from '../../utils/formatCurrency';
import { getPaymentCode, setPaymentCode } from '../../utils/sensitiveNav';
import { emailError } from '../../utils/email';
import { persistDemandeCreationResult } from '../../utils/publicDemandeValidation';

const CHECKS = 4;
const messageOf = (error, fallback) => (error instanceof Error && error.message ? error.message : fallback);

/** Lit l’adresse une fois : ancien lien /paiement/CODE et retour de SasPay. */
function readEntry() {
  const [, , legacyCode] = window.location.pathname.split('/');
  if (legacyCode) setPaymentCode(decodeURIComponent(legacyCode));
  const query = new URLSearchParams(window.location.search);
  const statut = (query.get('statut') || '').toUpperCase();
  const status = (query.get('status') || '').toLowerCase();
  return {
    code: getPaymentCode(),
    returned: Boolean(statut || status),
    failed: statut === 'ECHOUE' || ['declined', 'canceled', 'cancelled'].includes(status),
  };
}

export default function PublicPaymentPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const [{ code, returned, failed }] = useState(readEntry);
  // Demande tout juste envoyée : la page de SasPay s’ouvre seule, sans rien redemander.
  const [opening, setOpening] = useState(Boolean(location.state?.open && code));
  const started = useRef(false);
  const [demande, setDemande] = useState(null);
  const [loadError, setLoadError] = useState('');
  const [quote, setQuote] = useState(null);
  const [email, setEmail] = useState('');
  const [emailMessage, setEmailMessage] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState('');
  const fees = usePaymentFees(demande?.montant);

  useEffect(() => {
    // L’ordre d’ouvrir ne sert qu’une fois : un retour en arrière ne relance pas le paiement.
    if (window.location.pathname !== '/paiement' || window.location.search || location.state) {
      navigate('/paiement', { replace: true });
    }
  }, [navigate, location.state]);

  const load = useCallback(async () => {
    if (!code) return null;
    setLoadError('');
    try {
      const data = await requestService.getByTrackingCode(code);
      setDemande(data);
      return data;
    } catch (cause) {
      setLoadError(messageOf(cause, 'Impossible de charger votre demande.'));
      return null;
    }
  }, [code]);

  useEffect(() => { load(); }, [load]);

  useEffect(() => {
    if (!opening || started.current) return;
    started.current = true;
    paymentService.checkoutByTrackingCode(code)
      .then((data) => {
        if (data.paymentUrl) window.location.assign(data.paymentUrl);
        else {
          if (data.message) setError(data.message);
          setOpening(false);
          load();
        }
      })
      .catch((cause) => {
        setError(messageOf(cause, 'Le paiement n’a pas pu commencer. Réessayez.'));
        setOpening(false);
      });
  }, [opening, code, load]);

  // Retour depuis SasPay : le navigateur peut ressortir la page telle quelle, il faut la réveiller.
  useEffect(() => {
    const wake = (event) => {
      if (!event.persisted) return;
      setOpening(false);
      load();
    };
    window.addEventListener('pageshow', wake);
    return () => window.removeEventListener('pageshow', wake);
  }, [load]);

  // Payé : la confirmation prend le relais, avec le reçu.
  const paid = demande?.statutPaiement === 'PAYE';
  useEffect(() => {
    if (!paid) return;
    persistDemandeCreationResult({ codeSuivie: code, statutPaiement: 'PAYE' });
    navigate('/demande/confirmation', { replace: true });
  }, [paid, code, navigate]);

  // Au retour de SasPay, la confirmation peut arriver un peu après la personne.
  useEffect(() => {
    if (!code || !returned || failed) return undefined;
    let timer;
    let stopped = false;
    let attempt = 0;
    const check = async () => {
      attempt += 1;
      try { await paymentService.reconcileByTrackingCode(code); } catch { /* le prochain essai suffit */ }
      if (stopped) return;
      const data = await load();
      if (!stopped && data?.statutPaiement !== 'PAYE' && attempt < CHECKS) timer = window.setTimeout(check, 2500);
    };
    timer = window.setTimeout(check, 1500);
    return () => {
      stopped = true;
      window.clearTimeout(timer);
    };
  }, [code, returned, failed, load]);

  const online = isOnlineMode(demande?.modePaiement);
  const available = Boolean(demande) && !paid && demande.paiementDisponible !== false;
  const inProgress = !failed && (demande?.statutPaiement === 'EN_ATTENTE' || returned) && online;

  useEffect(() => {
    if (!available || !online) {
      setQuote(null);
      return undefined;
    }
    let cancelled = false;
    paymentService.quoteByTrackingCode(code)
      .then((data) => { if (!cancelled) setQuote(data); })
      .catch((cause) => { if (!cancelled) setError(messageOf(cause, 'Impossible de calculer le prix. Réessayez.')); });
    return () => { cancelled = true; };
  }, [available, online, code, demande?.typePaiementPublicId]);

  const run = async (name, task, fallback) => {
    if (busy) return;
    setBusy(name);
    setError('');
    try {
      await task();
    } catch (cause) {
      setError(messageOf(cause, fallback));
    } finally {
      setBusy('');
    }
  };

  const changeMode = (type) => run('mode', async () => {
    await requestService.updateTypePaiementByTrackingCode(code, type.publicId);
    await load();
  }, 'Impossible de changer le moyen de paiement.');

  const verify = () => run('verify', async () => {
    await paymentService.reconcileByTrackingCode(code);
    const data = await load();
    if (data?.statutPaiement !== 'PAYE') {
      setError('Le paiement n’est pas encore confirmé. Réessayez dans quelques minutes.');
    }
  }, 'Vérification impossible. Réessayez dans un instant.');

  const needsEmail = !demande?.emailFideleMasked;
  const pay = () => {
    const problem = needsEmail && !email.trim()
      ? 'Écrivez votre e-mail : la confirmation du paiement y est envoyée.'
      : emailError(email);
    setEmailMessage(problem || '');
    if (problem) {
      document.getElementById('paiement-email')?.focus();
      return;
    }
    run('pay', async () => {
      const data = await paymentService.checkoutByTrackingCode(code, email);
      if (data.paymentUrl) window.location.assign(data.paymentUrl);
      else {
        if (data.message) setError(data.message);
        await load();
      }
    }, 'Le paiement n’a pas pu commencer. Réessayez.');
  };

  if (opening) {
    return (
      <div className="site-width page page--narrow">
        <h1>La page de paiement s’ouvre</h1>
        <p className="page-lead" role="status">Votre demande est enregistrée. Un instant…</p>
        <CopyCode code={code} label="Code à garder" />
      </div>
    );
  }

  if (!code || !demande || paid) {
    return (
      <div className="site-width page page--narrow">
        <h1>Payer votre messe</h1>
        {code ? (
          <LoadState loading={!loadError} message={loadError} onRetry={load} />
        ) : (
          <>
            <p>Retrouvez d’abord votre demande avec votre téléphone ou votre code.</p>
            <Link className="btn btn-primary btn-wide" to="/suivi">Retrouver ma demande</Link>
          </>
        )}
      </div>
    );
  }

  return (
    <div className="site-width page page--narrow">
      <h1>{inProgress ? 'Votre paiement est en cours' : 'Payer votre messe'}</h1>
      <p className="page-lead">{demandeCelebration(demande)}, {demande.paroisseNom}</p>

      {failed ? (
        <p className="notice" role="status">
          Le paiement n’a pas abouti. Votre demande est gardée : vous pouvez réessayer.
        </p>
      ) : null}

      {!available ? (
        <p className="notice">{demande.paiementIndisponibleMotif || 'Cette demande ne peut pas être payée en ligne.'}</p>
      ) : null}

      {inProgress && available ? (
        <div className="notice" role="status">
          <p>
            Si vous avez déjà validé, <strong>ne payez pas une deuxième fois</strong>. La
            confirmation peut prendre quelques minutes.
          </p>
          <AppButton variant="secondary" onClick={verify} loading={busy === 'verify'}>Vérifier mon paiement</AppButton>
        </div>
      ) : null}

      {available ? (
        <>
          {online ? <PaymentFeeBreakdown quote={quote} /> : (
            <p>Vous aviez choisi de payer {formatCurrency(demande.montant)} en espèces au secrétariat. Vous pouvez aussi payer en ligne.</p>
          )}
          <PaymentChoice
            fees={fees}
            disabled={Boolean(busy)}
            value={demande.typePaiementPublicId}
            onChange={changeMode}
          />
          {online && needsEmail ? (
            <EmailInput
              id="paiement-email"
              value={email}
              problem={emailMessage}
              onChange={(value) => { setEmail(value); setEmailMessage(''); }}
              hint="La confirmation du paiement y est envoyée."
            />
          ) : null}
        </>
      ) : null}

      <CopyCode code={demande.codeSuivie || code} label="Code à garder" />
      {error ? <p className="field-error" role="alert">{error}</p> : null}

      <div className="page-actions">
        {available && online ? (
          <AppButton onClick={pay} loading={busy === 'pay'} disabled={busy === 'mode'}>
            {quote && !quote.providerFeesPending
              ? `Payer ${formatCurrency(quote.montantCharge)}`
              : inProgress ? 'Reprendre le paiement' : 'Payer avec SasPay'}
          </AppButton>
        ) : null}
      </div>
    </div>
  );
}
