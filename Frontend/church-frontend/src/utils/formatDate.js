function parseDate(value) {
  if (!value) return null;
  const raw = String(value).trim();
  const isoDay = raw.match(/^(\d{4})-(\d{2})-(\d{2})/);
  if (isoDay) {
    const date = new Date(`${isoDay[1]}-${isoDay[2]}-${isoDay[3]}T12:00:00`);
    return Number.isNaN(date.getTime()) ? null : date;
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}

/** Affichage long : « 16 août 2026 ». */
export function formatDate(value) {
  if (!value) return '—';
  const date = parseDate(value);
  if (!date) return typeof value === 'string' ? value : '—';
  return new Intl.DateTimeFormat('fr-FR', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  }).format(date).replace(/^1 /, '1er ');
}

/** Date ISO (YYYY-MM-DD) → « 16/08/2026 ». */
export function formatDateShort(value) {
  if (!value) return '';
  const raw = String(value).slice(0, 10);
  const [y, m, d] = raw.split('-');
  if (!y || !m || !d || y.length !== 4) return raw;
  return `${d}/${m}/${y}`;
}

/** Jour parlé : « vendredi 8 janvier », avec l’année seulement si elle prête à confusion. */
export function formatJour(value) {
  const date = parseDate(value);
  if (!date) return '';
  const near = Math.abs(date - Date.now()) < 300 * 86_400_000;
  return new Intl.DateTimeFormat('fr-FR', {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
    ...(near ? {} : { year: 'numeric' }),
  }).format(date).replace(/ 1 /, ' 1er ');
}

export function majuscule(text) {
  const value = String(text || '');
  return value.charAt(0).toUpperCase() + value.slice(1);
}

/** Une partie de la date : jour de la semaine, mois… */
export function formatPart(iso, options) {
  return new Date(`${iso}T12:00:00`).toLocaleDateString('fr-FR', options);
}

/** Regroupe des jours ({ iso }) par mois, dans l’ordre. */
export function groupByMonth(days) {
  const months = [];
  for (const day of days) {
    const key = day.iso.slice(0, 7);
    if (months.at(-1)?.key !== key) {
      const sameYear = Number(key.slice(0, 4)) === new Date().getFullYear();
      months.push({
        key,
        label: formatPart(day.iso, { month: 'long', ...(sameYear ? {} : { year: 'numeric' }) }),
        days: [],
      });
    }
    months.at(-1).days.push(day);
  }
  return months;
}
