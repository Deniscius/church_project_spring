import React from 'react';
import { Link } from 'react-router-dom';
import { ROLES } from '../../constants/roles';
import { ROUTES } from '../../constants/routes';
import { useAuth } from '../../hooks/useAuth';
import { formatJour } from '../../utils/formatDate';
import { internshipDaysLeft } from '../../utils/internship';

/** Les derniers jours d’un stage : la caisse doit être remise avant de partir. */
export default function InternNotice() {
  const { user } = useAuth();
  const left = internshipDaysLeft(user);
  if (left === null || left > 3 || [ROLES.CURE, ROLES.VICAIRE].includes(user.role)) return null;
  return (
    <aside className="email-notice">
      <p><strong>Votre stage se termine {left ? formatJour(user.stageFin) : 'aujourd’hui'}.</strong> Clôturez votre caisse avant de partir.</p>
      <div><Link className="btn btn-secondary" to={`${ROUTES.TREASURY}?vue=especes`}>Voir ma caisse</Link></div>
    </aside>
  );
}
