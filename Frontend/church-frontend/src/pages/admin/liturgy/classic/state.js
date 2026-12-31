import { formatHeure } from '../../../../utils/formatTime';

export function eventState(event) {
  if (event.status === 'CANCELLED') return { label: 'Annulé' };
  if (event.sourceState === 'REMOVED') return { label: 'Messe retirée', due: true };
  if (event.sourceState === 'REVIEW') return { label: 'À vérifier', due: true };
  if (event.status === 'PUBLISHED') return { label: 'Équipe publiée' };
  return event.assignments.length ? { label: 'Brouillon', due: true } : { label: 'Équipe à former', due: true };
}

const overlaps = (a, b) => a.startsAt < b.endsAt && a.endsAt > b.startsAt;

/** Pourquoi une personne ne peut pas servir à cette célébration ; vide si elle le peut. */
export function unavailable(personId, event, { absences, events }) {
  if (absences.some((absence) => absence.participantId === personId && overlaps(absence, event))) return 'absent';
  const other = events.find((item) => item.id !== event.id && item.status !== 'CANCELLED' && item.sourceState !== 'REMOVED'
    && overlaps(item, event) && item.assignments.some((link) => link.participantId === personId));
  return other ? `déjà pris à ${formatHeure(other.startsAt.slice(11, 16))}` : '';
}
