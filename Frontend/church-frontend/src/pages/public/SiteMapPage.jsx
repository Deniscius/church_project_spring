import React from 'react';
import { Link } from 'react-router-dom';
import Chevron from '../../components/ui/Chevron';
import { PUBLIC_INDEXABLE_ROUTES } from '../../seo/siteMeta';

// Les démarches des fidèles d’abord, le téléchargement Windows en dernier.
const pages = PUBLIC_INDEXABLE_ROUTES
  .filter((route) => route.path !== '/plan-du-site')
  .sort((a, b) => Number(a.path === '/telechargement') - Number(b.path === '/telechargement'));

export default function SiteMapPage() {
  return (
    <div className="site-width page">
      <h1>Plan du site</h1>
      <ul className="line-list">
        {[...pages, { path: '/admin/login', label: 'Espace paroisse', description: 'Réservé aux équipes des paroisses.' }].map((route) => (
          <li key={route.path}>
            <Link className="line-link" to={route.path}>
              <span>{route.label}<small>{route.description}</small></span>
              <Chevron />
            </Link>
          </li>
        ))}
      </ul>
    </div>
  );
}
