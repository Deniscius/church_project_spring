import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import LoadState from '../../components/public/LoadState';
import ReceiptPreviewButton from '../../components/ui/ReceiptPreviewButton';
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
    <div className="site-width page page--narrow">
      <h1>Votre facture</h1>
      {!codeSuivie && !loading ? (
        <>
          <p>Retrouvez d’abord votre demande avec votre téléphone ou votre code.</p>
          <Link className="btn btn-primary btn-wide" to="/suivi">Retrouver ma demande</Link>
        </>
      ) : null}
      {loading || error ? <LoadState loading={loading} message={error} /> : null}
      {facture ? (
        <>
          <dl className="review">
            {[
              ['Intention', facture.intention],
              ['Montant', formatCurrency(facture.montant)],
              ['Paiement', paymentStatusLabel(facture.statutPaiement)],
              ['Émise le', formatDate(facture.dateEmission)],
              ['Référence', facture.refFacture],
              ['Code de suivi', facture.codeSuivieDemande],
            ].map(([label, value]) => (
              <div className="review-line" key={label}>
                <dt>{label}</dt>
                <dd>{value || '—'}</dd>
              </div>
            ))}
          </dl>
          <div className="page-actions">
            <ReceiptPreviewButton
              codeSuivie={facture.codeSuivieDemande || codeSuivie}
              variant="primary"
              label={facture.statutPaiement === 'PAYE' ? 'Télécharger le reçu' : 'Voir le récapitulatif'}
            />
          </div>
        </>
      ) : null}
    </div>
  );
}
