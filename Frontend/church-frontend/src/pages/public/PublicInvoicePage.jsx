import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import PageHeader from '../../components/ui/PageHeader';
import PublicInvoiceCard from '../../components/public/PublicInvoiceCard';
import AppCard from '../../components/ui/AppCard';
import AppBadge from '../../components/ui/AppBadge';
import { invoiceService } from '../../services/invoice.service';
import { formatCurrency } from '../../utils/formatCurrency';
import { formatDate } from '../../utils/formatDate';
import { paymentStatusLabel } from '../../utils/statusMapper';
import { getInvoiceCode, setInvoiceCode } from '../../utils/sensitiveNav';

export default function PublicInvoicePage() {
  const navigate = useNavigate();
  const [codeSuivie, setCodeSuivie] = useState(() => getInvoiceCode());
  const [facture, setFacture] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  useEffect(() => {
    const parts = window.location.pathname.split('/').filter(Boolean);
    if (parts[0] === 'facture' && parts[1]) {
      setInvoiceCode(decodeURIComponent(parts[1]));
      setCodeSuivie(getInvoiceCode());
      navigate('/facture', { replace: true });
    }
  }, [navigate]);

  useEffect(() => {
    const code = codeSuivie || getInvoiceCode();
    if (!code) {
      setLoading(false);
      return;
    }
    const controller = new AbortController();
    (async () => {
      try {
        setLoading(true);
        setError(null);
        setFacture(null);
        const data = await invoiceService.getByTrackingCode(
          code,
          { signal: controller.signal }
        );
        if (!controller.signal.aborted) setFacture(data);
      } catch (e) {
        if (!controller.signal.aborted) {
          setError(e instanceof Error ? e.message : 'Erreur');
        }
      } finally {
        if (!controller.signal.aborted) setLoading(false);
      }
    })();
    return () => controller.abort();
  }, [codeSuivie]);

  return (
    <div className="stack public-page">
      <PageHeader title="Votre facture" />
      {!codeSuivie && !loading ? (
        <div className="card stack" style={{ alignItems: 'flex-start' }}>
          <p style={{ margin: 0 }}>
            Pour afficher votre facture, retrouvez d’abord votre demande avec son code de suivi ou votre téléphone.
          </p>
          <Link className="btn btn-primary" to="/suivi">Retrouver ma demande</Link>
        </div>
      ) : null}
      {codeSuivie || loading ? <div className="grid-2">
        <PublicInvoiceCard codeSuivie={facture?.codeSuivieDemande || codeSuivie} />
        <AppCard title="Détails">
          {loading ? (
            <p className="muted" role="status" aria-live="polite">Chargement…</p>
          ) : null}
          {error ? <p className="text-red-600" role="alert">{error}</p> : null}
          {facture ? (
            <div className="info-list">
              <div className="info-row">
                <span>Référence</span>
                <strong>{facture.refFacture}</strong>
              </div>
              <div className="info-row">
                <span>Code suivi</span>
                <span>{facture.codeSuivieDemande}</span>
              </div>
              <div className="info-row">
                <span>Montant</span>
                <span>{formatCurrency(facture.montant != null ? Number(facture.montant) : 0)}</span>
              </div>
              <div className="info-row">
                <span>Statut</span>
                <AppBadge value={facture.statutPaiement} label={paymentStatusLabel(facture.statutPaiement)} />
              </div>
              <div className="info-row">
                <span>Émise le</span>
                <span>{formatDate(facture.dateEmission)}</span>
              </div>
            </div>
          ) : null}
        </AppCard>
      </div> : null}
    </div>
  );
}
