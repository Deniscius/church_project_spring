/**
 * Copie publique des paroisses, horaires et tarifs, gardée par Vercel. Une copie ancienne est servie
 * aussitôt pendant que la nouvelle est demandée au serveur : c'est aussi ce qui le réveille.
 */
const ID = '[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}';
const ALLOWED = new RegExp(`^/(?:${[
  'paroisses/public',
  'horaires/public/paroisses-actives',
  `horaires/paroisse/${ID}`,
  `type-demandes/paroisse/${ID}`,
  `forfait-tarifs/type-demande/${ID}/actifs`,
  'type-paiement',
  'paiements/frais\\?montant=\\d{1,7}',
  'plans-saas/public',
  'doyennes',
  `paroisses/annuaire/${ID}`,
].join('|')})$`, 'i');

export const config = { maxDuration: 60 };

export default async function handler(request, response) {
  const path = String(request.query.chemin || '');
  const base = String(process.env.VITE_API_BASE_URL || '').trim().replace(/\/$/, '');
  response.setHeader('Cache-Control', 'no-store');
  if (request.method !== 'GET' || !ALLOWED.test(path)) return response.status(404).json({ message: 'Introuvable' });
  if (!/^https:\/\//.test(base)) return response.status(503).json({ message: 'Copie indisponible' });
  try {
    const upstream = await fetch(base + path, {
      headers: { Accept: 'application/json' }, signal: AbortSignal.timeout(55_000),
    });
    if (!upstream.ok || !(upstream.headers.get('content-type') || '').includes('json')) throw new Error();
    const data = await upstream.json();
    response.setHeader('Cache-Control', 'public, max-age=0, must-revalidate');
    response.setHeader('Vercel-CDN-Cache-Control', 'max-age=60, stale-while-revalidate=604800');
    return response.status(200).json(data);
  } catch {
    return response.status(503).json({ message: 'Copie indisponible' });
  }
}
