import React from 'react';
import { Link } from 'react-router-dom';
import PageHeader from '../../components/ui/PageHeader';
import { PUBLIC_INDEXABLE_ROUTES } from '../../seo/siteMeta';

// Les démarches des fidèles d’abord, le téléchargement Windows en dernier.
const pages = PUBLIC_INDEXABLE_ROUTES
  .filter((route) => route.path !== '/plan-du-site')
  .sort((a, b) => Number(a.path === '/telechargement') - Number(b.path === '/telechargement'));

export default function SiteMapPage() {
  return (
    <div className="container stack site-map-page">
      <PageHeader
        title="Plan du site"
        subtitle="Toutes les pages, pour les fidèles et les paroisses."
      />

      <section aria-labelledby="pages-publiques-title" className="site-map-section">
        <h2 id="pages-publiques-title" className="site-map-heading">
          Pages publiques
        </h2>
        <ul className="site-map-list">
          {pages.map((route) => (
            <li key={route.path}>
              <Link to={route.path}>{route.label}</Link>
              <p className="muted">{route.description}</p>
            </li>
          ))}
        </ul>
      </section>

      <section aria-labelledby="espace-paroisse-title" className="site-map-section">
        <h2 id="espace-paroisse-title" className="site-map-heading">
          Espace paroisse
        </h2>
        <ul className="site-map-list">
          <li>
            <Link to="/admin/login">Connexion</Link>
            <p className="muted">Réservé aux équipes des paroisses.</p>
          </li>
        </ul>
      </section>
    </div>
  );
}
