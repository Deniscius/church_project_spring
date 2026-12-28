import { formatDate } from './formatDate';

/** Période de service dans une paroisse : « depuis le… » ou « du… au… ». */
export function servicePeriod({ du, au }) {
  if (!au) return du ? `depuis le ${formatDate(du)}` : 'en ce moment';
  return du ? `du ${formatDate(du)} au ${formatDate(au)}` : `jusqu’au ${formatDate(au)}`;
}
