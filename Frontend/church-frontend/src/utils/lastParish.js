/** Paroisse de la dernière demande envoyée depuis ce téléphone (nom et identifiant, rien d’autre). */
const KEY = 'missanye_derniere_paroisse';

export function lastParish() {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY));
    return saved?.publicId && saved?.nom ? saved : null;
  } catch {
    return null;
  }
}

export function rememberParish({ publicId, nom }) {
  try {
    localStorage.setItem(KEY, JSON.stringify({ publicId, nom }));
  } catch {
    /* stockage indisponible : la paroisse sera redemandée */
  }
}
