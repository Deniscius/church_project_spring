import React, { useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { ROUTES } from '../../constants/routes';
import { profileService } from '../../services/user.service';
import { isMadeUpEmail } from '../../utils/madeUpEmail';

const LATER = 'missanye_email_plus_tard';

/** Invite, sans bloquer, à donner une adresse que la personne lit vraiment. */
export default function EmailNotice() {
  const { pathname } = useLocation();
  const [later, setLater] = useState(() => sessionStorage.getItem(LATER) === '1');
  const { data: profile } = useQuery({ queryKey: ['profil'], queryFn: profileService.get, enabled: !later, staleTime: 5 * 60_000, refetchOnWindowFocus: false, retry: false });
  if (later || pathname === ROUTES.PROFILE || profile?.emailVerified !== false) return null;
  const known = profile.email && !isMadeUpEmail(profile.email);
  return (
    <aside className="email-notice">
      <p>
        <strong>{known ? 'Confirmez votre adresse e-mail.' : 'Ajoutez votre adresse e-mail.'}</strong>{' '}
        Elle vous servira si vous oubliez votre mot de passe.
      </p>
      <div>
        <Link className="btn btn-secondary" to={ROUTES.PROFILE}>{known ? 'Confirmer' : 'Ajouter'}</Link>
        <button type="button" className="text-action" onClick={() => { sessionStorage.setItem(LATER, '1'); setLater(true); }}>Plus tard</button>
      </div>
    </aside>
  );
}
