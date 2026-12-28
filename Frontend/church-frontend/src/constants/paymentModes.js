/** Façons de payer, dans l’ordre où elles sont proposées. */
export const PAYMENT_MODES = {
  TMONEY: 'T-Money',
  FLOOZ: 'Flooz',
  CARTE: 'Carte bancaire',
  ESPECES: 'En espèces, au secrétariat',
};

const ORDER = Object.keys(PAYMENT_MODES);

export const isOnlineMode = (mode) => ['TMONEY', 'FLOOZ', 'CARTE'].includes(String(mode || '').toUpperCase());

export function paymentModeLabel(mode, fallback = '') {
  return PAYMENT_MODES[String(mode || '').toUpperCase()] || fallback;
}

export function sortPaymentTypes(types) {
  return (types || [])
    .filter((type) => type.isActive !== false && !type.statusDel)
    .sort((a, b) => ORDER.indexOf(a.mode) - ORDER.indexOf(b.mode));
}
