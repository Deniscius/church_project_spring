const plain = (value) => String(value ?? '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase('fr');

/** Chaque mot cherché doit se trouver dans l’un des champs, sans tenir compte des accents. */
export function matches(search, ...fields) {
  const text = plain(fields.join(' '));
  return plain(search).split(/\s+/).every((word) => text.includes(word));
}
