/** Adresse que Missanye donnait d’office aux comptes : personne n’y lit de courrier. */
export const isMadeUpEmail = (value) => /@([a-z0-9-]+\.)*missanye\.com$/i.test(String(value ?? '').trim());
