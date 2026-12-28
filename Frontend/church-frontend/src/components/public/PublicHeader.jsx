import React, { useEffect, useRef, useState } from 'react';
import { Link, NavLink } from 'react-router-dom';
import BrandLogo from '../ui/BrandLogo';

const MAIN_LINKS = [
  { to: '/horaires', label: 'Horaires des messes' },
  { to: '/suivi', label: 'Retrouver ma demande' },
  { to: '/admin/login', label: 'Espace paroisse' },
];

const PARISH_LINKS = [
  { to: '/inscription-paroisse', label: 'Inscrire ma paroisse' },
  { to: '/offres', label: 'Offres et tarifs' },
  { to: '/telechargement', label: 'Application Windows' },
];

export default function PublicHeader({ blue = false }) {
  const [open, setOpen] = useState(false);
  const rootRef = useRef(null);
  const toggleRef = useRef(null);

  useEffect(() => {
    if (!open) return undefined;
    const onKey = (event) => {
      if (event.key !== 'Escape') return;
      setOpen(false);
      toggleRef.current?.focus();
    };
    const onPointer = (event) => {
      if (!rootRef.current?.contains(event.target)) setOpen(false);
    };
    document.addEventListener('keydown', onKey);
    document.addEventListener('pointerdown', onPointer);
    return () => {
      document.removeEventListener('keydown', onKey);
      document.removeEventListener('pointerdown', onPointer);
    };
  }, [open]);

  const close = () => setOpen(false);

  return (
    <header className="site-header" ref={rootRef}>
      <div className="site-width site-bar">
        <Link to="/" className="site-brand" onClick={close}>
          <BrandLogo size={46} alt="" tone={blue ? 'clair' : 'couleur'} />
          Missanye
        </Link>

        <nav className="site-nav" aria-label="Navigation principale">
          {MAIN_LINKS.map((link) => (
            <NavLink key={link.to} to={link.to}>{link.label}</NavLink>
          ))}
        </nav>

        <button
          ref={toggleRef}
          type="button"
          className="site-menu-button"
          aria-expanded={open}
          aria-controls="menu-du-site"
          onClick={() => setOpen((value) => !value)}
        >
          {open ? 'Fermer' : 'Menu'}
        </button>
      </div>

      <nav id="menu-du-site" className="site-menu" aria-label="Menu" hidden={!open}>
        {[{ to: '/demande', label: 'Faire une demande' }, ...MAIN_LINKS, ...PARISH_LINKS].map((link) => (
          <NavLink key={link.to} to={link.to} onClick={close}>{link.label}</NavLink>
        ))}
      </nav>
    </header>
  );
}
