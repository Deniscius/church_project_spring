import React from 'react';
import { Link, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { ROUTES } from '../../../constants/routes';
import { invoiceService } from '../../../services/invoice.service';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { paymentModeLabel } from '../../../constants/paymentModes';
import { formatFideleName } from '../../../utils/personName';
import { paymentStatusLabel } from '../../../utils/statusMapper';

/** Lignes renseignées seulement : une case vide n’apprend rien. */
function Facts({ title, rows }) {
  const known = rows.filter(([, value]) => value);
  if (!known.length) return null;
  return (
    <section>
      <h2>{title}</h2>
      <dl className="facts">{known.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl>
    </section>
  );
}
const money = (value) => (value == null ? '' : formatCurrency(value));

export default function InvoiceDetailsPage() {
  const { id } = useParams();
  const { data: invoice, isLoading, error, refetch } = useQuery({ queryKey: ['factures', id], queryFn: () => invoiceService.getById(id) });
  const payment = invoice?.reglement;
  const paid = invoice?.statutPaiement === 'PAYE';

  return (
    <div className="stack">
      <PageHeader title={invoice?.refFacture ? `Facture ${invoice.refFacture}` : 'Facture'} subtitle={invoice ? `Du ${formatJour(invoice.dateEmission)}` : null} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher cette facture.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {invoice ? (
        <>
          <section>
            <div className="sum">
              <p>{formatFideleName(invoice.prenomFidele, invoice.nomFidele)}</p>
              <strong>{formatCurrency(invoice.montant)}</strong>
              <p className={paid ? 'muted' : 'due'}>
                {paymentStatusLabel(invoice.statutPaiement)}{paid && invoice.datePaiement ? ` le ${formatJour(invoice.datePaiement)}` : ''}
              </p>
            </div>
            {invoice.demandePublicId ? (
              <div className="button-row">
                <Link className="btn btn-secondary" to={`${ROUTES.REQUESTS}/${invoice.demandePublicId}`} state={{ from: `${ROUTES.INVOICES}/${id}` }}>Voir la demande</Link>
              </div>
            ) : null}
          </section>
          {payment ? (
            <Facts
              title="Où va l’argent"
              rows={[
                ['Payé par le fidèle', money(payment.montantCharge ?? invoice.montant)],
                ['Frais du paiement en ligne', payment.montantFraisAgregateur ? money(payment.montantFraisAgregateur) : ''],
                ['Part de Missanye', payment.montantFraisPlateforme ? money(payment.montantFraisPlateforme) : ''],
                ['Revient à la paroisse', money(payment.montantNet)],
              ]}
            />
          ) : null}
          {payment ? (
            <Facts
              title="Paiement"
              rows={[
                ['Moyen', payment.modePaiement === 'ESPECES' || invoice.modePaiement === 'ESPECES' ? 'Espèces' : paymentModeLabel(invoice.modePaiement, invoice.typePaiementLibelle)],
                ['Date', payment.datePaiement ? majuscule(formatJour(payment.datePaiement)) : ''],
                ['Numéro du payeur', payment.numeroPayeur],
                ['Transaction', payment.idTransaction],
                ['État', payment.statut && payment.statut !== invoice.statutPaiement ? paymentStatusLabel(payment.statut) : ''],
              ]}
            />
          ) : null}
          <Facts
            title="Demande"
            rows={[
              ['Intention', invoice.intention],
              ['Type', invoice.typeDemandeLibelle],
              ['Forfait', invoice.forfaitNom],
              ['Téléphone', invoice.telFidele],
              ['E-mail', invoice.emailFidele],
              ['Code de suivi', invoice.codeSuivieDemande],
            ]}
          />
        </>
      ) : null}
    </div>
  );
}
