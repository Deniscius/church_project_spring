import { celebrationsOf } from './celebrationText';
import { formatCurrency } from './formatCurrency';
import { formatHeure } from './formatTime';
import { formatPart, majuscule } from './formatDate';

/** Où en est une demande, en quelques mots. due : la paroisse a quelque chose à faire. */
export function demandeState(demande) {
  if (demande.statusDel) return { label: 'Archivée' };
  if (demande.statutDemande === 'ANNULEE') return { label: 'Annulée' };
  if (demande.statutDemande === 'REJETEE') return { label: 'Refusée' };
  if (demande.statutDemande === 'EN_ATTENTE') return { label: 'À accepter', due: true };
  if (demande.statutPaiement === 'EN_ATTENTE') return { label: 'Paiement en cours' };
  if (demande.statutPaiement !== 'PAYE') return { label: `À payer, ${formatCurrency(demande.montant).replace(/CFA$/, '').trim()}`, due: true };
  return { label: demande.statutDemande === 'TERMINEE' ? 'Messe célébrée' : 'Payée' };
}

const jourMois = (iso) => formatPart(iso, { day: 'numeric', month: 'short' }).replace(/^1 /, '1er ');

/** « Ven. 1er janv., 6 h 30 » ou « Du 2 au 10 janv. ». */
export function demandeDates(demande) {
  const slots = celebrationsOf(demande);
  if (!slots.length) return '';
  const first = slots[0].date;
  const last = slots.at(-1).date;
  if (first !== last) {
    const debut = first.slice(0, 7) === last.slice(0, 7) ? jourMois(first).split(' ')[0] : jourMois(first);
    return `Du ${debut} au ${jourMois(last)}`;
  }
  return [
    `${majuscule(formatPart(first, { weekday: 'short' }))} ${jourMois(first)}`,
    formatHeure(slots[0].heure),
  ].filter(Boolean).join(', ');
}
