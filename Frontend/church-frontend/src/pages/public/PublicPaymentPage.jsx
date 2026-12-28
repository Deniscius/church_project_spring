import React, { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import AppButton from '../../components/ui/AppButton';
import AppInput from '../../components/ui/AppInput';
import CopyCode from '../../components/public/CopyCode';
import LoadState from '../../components/public/LoadState';
import PaymentChoice from '../../components/public/PaymentChoice';
import PaymentFeeBreakdown from '../../components/public/PaymentFeeBreakdown';
import { usePaymentFees } from '../../hooks/queries/usePaymentFees';
import { isOnlineMode } from '../../constants/paymentModes';
import { paymentService } from '../../services/payment.service';
import { requestService } from '../../services/request.service';
import { demandeCelebration } from '../../utils/celebrationText';
import { formatCurrency } from '../../utils/formatCurrency';
import { getPaymentCode, setPaymentCode } from '../../utils/sensitiveNav';
import { emailError, persistDemandeCreationResult } from '../../utils/publicDemandeValidation';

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
  const [{ code, returned, failed }] = useState(readEntry);
  const [demande, setDemande] = useState(null);
  const [loadError, setLoadError] = useState('');
  const [quote, setQuote] = useState(null);
  const [email, setEmail] = useState('');
  const [emailMessage, setEmailMessage] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState('');
  const fees = usePaymentFees(demande?.montant);

  useEffect(() => {
    if (window.location.pathname !== '/paiement' || window.location.search) {
      navigate('/paiement', { replace: true });
    }
  }, [navigate]);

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
            <div className="form-field">
              <label htmlFor="paiement-email">E-mail</label>
              <AppInput
                id="paiement-email"
                type="email"
                autoComplete="email"
                maxLength={150}
                value={email}
                aria-invalid={Boolean(emailMessage)}
                onChange={(event) => { setEmail(event.target.value); setEmailMessage(''); }}
              />
              <small className="muted">La confirmation du paiement y est envoyée.</small>
              {emailMessage ? <p className="field-error" role="alert">{emailMessage}</p> : null}
            </div>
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
