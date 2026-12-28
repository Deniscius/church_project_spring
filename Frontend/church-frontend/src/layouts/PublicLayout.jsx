import React, { useLayoutEffect } from 'react';
import { Outlet, useLocation } from 'react-router-dom';
import PublicHeader from '../components/public/PublicHeader';
import PublicFooter from '../components/public/PublicFooter';
import '../styles/public.css';

/** Pages sur fond teinté : l’accueil et la confirmation. */
const TINTED_PAGES = ['/', '/demande/confirmation'];

export default function PublicLayout() {
  const { pathname } = useLocation();
  const tinted = TINTED_PAGES.includes(pathname);
  // La demande a son propre cadre : une question par écran, sans menu autour.
  const focused = pathname === '/demande';

  // Posé sur la racine pour couvrir aussi les fenêtres, affichées hors de la page.
  useLayoutEffect(() => {
    document.documentElement.setAttribute('data-site', 'public');
    return () => document.documentElement.removeAttribute('data-site');
  }, []);

  return (
    <div className={`site${tinted ? ' site--tint' : ''}`}>
      <a className="skip-link" href="#contenu-principal">
        Aller au contenu
      </a>
      {focused ? <Outlet /> : (
        <>
          <PublicHeader key={pathname} />
          <main id="contenu-principal" className="site-main">
            <Outlet />
          </main>
          <PublicFooter />
        </>
      )}
    </div>
  );
}
