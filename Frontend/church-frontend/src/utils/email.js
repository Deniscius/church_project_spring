const PATTERN = /^[^\s@]+@[^\s@.]+(\.[^\s@.]+)*\.[^\s@.]{2,}$/;

/** Les messageries que l’on rencontre le plus ; une adresse à une faute près est signalée. */
const USUAL = ['gmail.com', 'yahoo.fr', 'yahoo.com', 'hotmail.com', 'hotmail.fr', 'outlook.com', 'outlook.fr', 'icloud.com', 'live.fr', 'live.com', 'orange.fr'];
const REAL = new Set([...USUAL, 'mail.com', 'ymail.com', 'gmx.com', 'gmx.fr', 'free.fr', 'me.com', 'proton.me', 'yahoo.ca', 'yahoo.co.uk']);

export function emailError(value) {
  const text = String(value ?? '').trim();
  if (!text || (PATTERN.test(text) && text.length <= 150)) return null;
  return 'Cette adresse est mal écrite. Exemple : prenom.nom@gmail.com';
}

/** Nombre de lettres ajoutées, oubliées, changées ou inversées. */
function mistakes(a, b) {
  const grid = Array.from({ length: a.length + 1 }, (_, i) => [i, ...Array(b.length).fill(0)]);
  for (let j = 1; j <= b.length; j += 1) grid[0][j] = j;
  for (let i = 1; i <= a.length; i += 1) {
    for (let j = 1; j <= b.length; j += 1) {
      const same = a[i - 1] === b[j - 1] ? 0 : 1;
      grid[i][j] = Math.min(grid[i - 1][j] + 1, grid[i][j - 1] + 1, grid[i - 1][j - 1] + same);
      if (i > 1 && j > 1 && a[i - 1] === b[j - 2] && a[i - 2] === b[j - 1]) grid[i][j] = Math.min(grid[i][j], grid[i - 2][j - 2] + 1);
    }
  }
  return grid[a.length][b.length];
}

/** « afi@gmial.com » devient « afi@gmail.com ». Rien si l’adresse semble juste. */
export function emailSuggestion(value) {
  const text = String(value ?? '').trim();
  const at = text.lastIndexOf('@');
  if (at < 1) return null;
  const domain = text.slice(at + 1).toLowerCase();
  if (domain.length < 5 || REAL.has(domain)) return null;
  const [closest] = USUAL.map((name) => ({ name, gap: mistakes(domain, name) })).sort((a, b) => a.gap - b.gap);
  return closest.gap <= (domain.length > 7 ? 2 : 1) ? `${text.slice(0, at)}@${closest.name}` : null;
}
