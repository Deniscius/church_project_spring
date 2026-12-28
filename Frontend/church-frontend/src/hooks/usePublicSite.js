import { useLayoutEffect } from 'react';

/** Style du site public. Posé sur la racine pour couvrir aussi les fenêtres, affichées hors de la page. */
export function usePublicSite() {
  useLayoutEffect(() => {
    document.documentElement.setAttribute('data-site', 'public');
    return () => document.documentElement.removeAttribute('data-site');
  }, []);
}
