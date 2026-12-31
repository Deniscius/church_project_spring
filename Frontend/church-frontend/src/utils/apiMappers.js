import { formatFideleName } from './personName';

export function mapParoisseToTenant(p) {
  if (!p) return null;
  return {
    id: p.publicId || p.id,
    name: p.nom,
    city: p.doyenneNom || '',
    email: p.email || '',
    phone: p.telephone || '',
    subscriptionExpiresAt: p.subscriptionExpiresAt || null,
    isSystem: Boolean(p.isSystem),
    statutTenant: p.statutTenant || null,
    liturgyFollowUp: Boolean(p.liturgyFollowUp),
    parishLife: Boolean(p.parishLife),
    catechism: Boolean(p.catechism),
    raw: p,
  };
}

export function mapFactureToInvoiceRow(f) {
  const reglement = f.reglement || null;
  const objet = [f.typeDemandeLibelle, f.forfaitNom].filter(Boolean).join(' — ');

  return {
    id: f.publicId,
    number: f.refFacture,
    trackingCode: f.codeSuivieDemande || '—',
    applicant: formatFideleName(f.prenomFidele, f.nomFidele),
    contact: f.telFidele || f.emailFidele || '—',
    intention: f.intention || '—',
    object: objet || '—',
    amount: f.montant != null ? Number(f.montant) : null,
    // Net réellement crédité à la paroisse : montant facturé moins frais agrégateur.
    netAmount: reglement?.montantNet != null ? Number(reglement.montantNet) : null,
    fees: reglement?.montantFrais != null ? Number(reglement.montantFrais) : null,
    status: f.statutPaiement,
    issuedAt: f.dateEmission || null,
    paidAt: f.datePaiement || reglement?.datePaiement || null,
    paymentMode: f.modePaiement || null,
    paymentLabel: f.typePaiementLibelle || null,
    provider: reglement?.provider || null,
    transactionId: reglement?.idTransaction || null,
    demandeId: f.demandePublicId || null,
    _raw: f,
  };
}
