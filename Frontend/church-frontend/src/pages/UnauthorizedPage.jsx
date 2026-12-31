import React from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../hooks/useAuth';
import { ROLE_LABELS } from '../constants/roles';

/**
 * Page d'accès refusé (403 Unauthorized).
 */
export function UnauthorizedPage() {
  const navigate = useNavigate();
  const { user } = useAuth();

  const handleGoBack = () => {
    navigate(-1);
  };

  const handleGoHome = () => {
    if (user?.isGlobal === true) {
      navigate('/admin/plateforme');
    } else if (user?.role === 'ADMIN' || user?.role === 'CATECHISTE') {
      navigate('/admin/dashboard');
    } else if (user?.role === 'SECRETAIRE' || user?.role === 'CURE' || user?.role === 'VICAIRE' || user?.role === 'COMPTABLE_LOCAL') {
      navigate('/admin/demandes');
    } else {
      navigate('/');
    }
  };

  return (
    <main className="page-section">
      <div className="container" style={{ maxWidth: 620, paddingTop: 64 }}>
        <div className="card stack">
          <h1 className="page-title">Vous n’avez pas accès à cette page</h1>
          <p className="page-subtitle">
            Votre rôle{ROLE_LABELS[user?.role] ? `, ${ROLE_LABELS[user.role].toLowerCase()},` : ''} ne permet pas de l’ouvrir.
            Si vous en avez besoin, demandez à l’administrateur.
          </p>
          <div className="button-row">
            <button onClick={handleGoBack} className="btn btn-secondary">Retour</button>
            <button onClick={handleGoHome} className="btn btn-primary">Aller à mon accueil</button>
          </div>
        </div>
      </div>
    </main>
  );
}

export default UnauthorizedPage;
