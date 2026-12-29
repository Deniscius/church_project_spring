import { apiClient } from './apiClient';
import { watchSlowness } from './slowService';

/**
 * Paroisses, horaires et tarifs s'affichent sans attendre un serveur endormi : on montre la dernière
 * copie connue, puis la réponse du serveur la remplace. Rien de personnel n'est copié ici.
 */
const PATIENCE_MS = 1_500;
const RETRY_MS = 10_000;
const RETRIES = 24;
const MAX_AGE_MS = 7 * 24 * 60 * 60_000;
const PREFIX = 'missanye:catalogue:';

const wait = (ms) => new Promise((resolve) => { setTimeout(resolve, ms); });

function readCopy(path) {
  try {
    const copy = JSON.parse(localStorage.getItem(PREFIX + path));
    return copy && Date.now() - copy.at < MAX_AGE_MS ? copy.data : null;
  } catch {
    return null;
  }
}

function saveCopy(path, data) {
  try {
    localStorage.setItem(PREFIX + path, JSON.stringify({ at: Date.now(), data }));
  } catch {
    /* mémoire du navigateur pleine ou interdite : la copie du site suffit */
  }
}

/** Première visite : la copie gardée par l'hébergeur du site (voir api/catalogue.js). */
async function siteCopy(path) {
  const response = await fetch(`/api/catalogue?chemin=${encodeURIComponent(path)}`, { credentials: 'omit' });
  if (!response.ok || !(response.headers.get('content-type') || '').includes('json')) throw new Error('Pas de copie');
  return response.json();
}

async function live(path, retries) {
  for (let left = retries; ; left -= 1) {
    try {
      const data = await apiClient(path, {}, { quiet: true });
      saveCopy(path, data);
      return data;
    } catch (error) {
      if (left <= 0 || (error.status && error.status < 500)) throw error;
      await wait(RETRY_MS);
    }
  }
}

/** Fonction de requête React Query pour une lecture publique. */
export const catalogueQuery = (path) => async ({ client, queryKey }) => {
  const answer = live(path, 0);
  const copy = readCopy(path);
  const fresh = await Promise.race([
    answer.then((data) => ({ data }), (error) => ({ error })),
    wait(copy ? PATIENCE_MS / 3 : PATIENCE_MS),
  ]);
  if (fresh?.data !== undefined) return fresh.data;
  if (fresh?.error?.status && fresh.error.status < 500) throw fresh.error;

  const shown = copy ?? await siteCopy(path).catch(() => null);
  if (shown === null) return watchSlowness(answer.catch(() => live(path, 3)));

  answer.catch(() => live(path, RETRIES))
    .then((data) => client.setQueryData(queryKey, data))
    .catch(() => {});
  return shown;
};
