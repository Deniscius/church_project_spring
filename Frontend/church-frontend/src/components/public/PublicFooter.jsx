import React from 'react';
import { Link } from 'react-router-dom';
import ThemeToggle from '../ui/ThemeToggle';

const LINKS = [
  { to: '/inscription-paroisse', label: 'Inscrire ma paroisse' },
  { to: '/offres', label: 'Offres et tarifs' },
  { to: '/telechargement', label: 'Application Windows' },
  { to: '/plan-du-site', label: 'Plan du site' },
];

export default function PublicFooter() {
  return (
    <footer className="site-footer">
      <div className="site-width site-footer-bar">
        <nav aria-label="Bas de page">
          {LINKS.map((link) => <Link key={link.to} to={link.to}>{link.label}</Link>)}
        </nav>
        <ThemeToggle />
        <p>© {new Date().getFullYear()} Missanye, Lomé</p>
      </div>
    </footer>
  );
}
