import React from 'react';
import { Link } from 'react-router-dom';

const RELEASES = 'https://github.com/Deniscius/church_project_spring/releases/latest';

export default function DesktopDownloadPage() {
  return (
    <div className="site-width page page--narrow">
      <h1>Missanye pour Windows</h1>
      <p className="page-lead">
        L’espace de votre paroisse sur l’ordinateur du secrétariat, même quand la connexion est coupée.
      </p>

      <div className="page-actions">
        <a className="btn btn-primary" href={`${RELEASES}/download/Missanye-Setup.exe`}>
          Télécharger pour Windows
        </a>
        <a href={RELEASES} target="_blank" rel="noopener noreferrer">Voir les nouveautés</a>
      </div>

      <section className="page-part">
        <h2>Comment l’installer</h2>
        <ol className="plain-list">
          <li>Ouvrez le fichier téléchargé et acceptez l’installation. Il faut les droits d’administrateur.</li>
          <li>Connectez-vous une première fois avec Internet et le compte de votre paroisse.</li>
          <li>Travaillez normalement. Ce que vous faites sans connexion est envoyé dès qu’elle revient.</li>
        </ol>
      </section>

      <section className="page-part">
        <h2>Déjà installé ?</h2>
        <p>
          Dans l’application, ouvrez Paramètres, puis « Application et mises à jour », puis
          « Rechercher une mise à jour ». Vous pouvez aussi relancer l’installation depuis cette page.
        </p>
        <Link to="/admin/login">Ouvrir l’espace paroisse sur le web</Link>
      </section>
    </div>
  );
}
