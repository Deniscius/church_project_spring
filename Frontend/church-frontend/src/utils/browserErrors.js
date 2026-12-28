import { monitoringService } from '../services/monitoring.service';

const MAX_REPORTS = 5;
const sent = new Set();

/** Signale une erreur d’affichage au suivi technique. N’échoue jamais et n’envoie aucune saisie. */
export function reportBrowserError(error, componentStack = '') {
  if (import.meta.env.DEV || !error) return;
  const message = String(error.message || error).slice(0, 1000);
  // Déjà connues du serveur (réponse en erreur) ou sans rapport avec le site.
  if (error.status || error.name === 'AbortError' || /ResizeObserver|^Script error/i.test(message)) return;
  if (/momentanément indisponible|failed to fetch$|networkerror|load failed$/i.test(message)) return;
  if (sent.has(message) || sent.size >= MAX_REPORTS) return;
  sent.add(message);
  monitoringService.reportBrowserError({
    type: String(error.name || 'Error').slice(0, 80),
    message,
    page: window.location.pathname.slice(0, 300),
    stack: `${error.stack || ''}\n${componentStack || ''}`.slice(0, 4000),
  }).catch(() => {});
}

/** Erreurs hors de l’affichage React : clics, minuteries, promesses oubliées. */
export function watchBrowserErrors() {
  window.addEventListener('error', (event) => {
    // Les extensions du navigateur ne nous concernent pas.
    if (event.filename && !event.filename.startsWith(window.location.origin)) return;
    if (event.error) reportBrowserError(event.error);
  });
  window.addEventListener('unhandledrejection', (event) => {
    if (event.reason instanceof Error) reportBrowserError(event.reason);
  });
}
