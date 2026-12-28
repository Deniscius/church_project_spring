import React from 'react';

/** Passage d’une page à l’autre ; rien ne s’affiche quand tout tient sur une page. */
export default function Pager({ data, page, onChange, busy = false }) {
  const total = data?.totalElements ?? 0;
  const size = data?.size || 20;
  if (total <= size && page === 0) return null;
  const first = page * size + 1;
  return (
    <nav className="pager" aria-label="Pages de la liste">
      <button type="button" className="btn btn-secondary" disabled={page <= 0 || busy} onClick={() => onChange(page - 1)}>
        Précédent
      </button>
      <span role="status">{total ? `${first} à ${Math.min(total, first + size - 1)} sur ${total}` : 'Aucun résultat'}</span>
      <button type="button" className="btn btn-secondary" disabled={first + size > total || busy} onClick={() => onChange(page + 1)}>
        Suivant
      </button>
    </nav>
  );
}
