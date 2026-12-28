import React from 'react';
import { useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { ROUTES } from '../../../constants/routes';
import { useTenant } from '../../../hooks/useTenant';
import { comptabiliteService } from '../../../services/inscription.service';
import { mapParoisseToTenant } from '../../../utils/apiMappers';

const NAME = 'Modèle des nouvelles paroisses';
const SECTIONS = [
  { to: ROUTES.REQUEST_TYPES, label: 'Messes et tarifs', hint: 'Intention, triduum, neuvaine, trentaine, et leurs prix' },
  { to: ROUTES.SCHEDULES, label: 'Horaires', hint: 'Les messes de la semaine' },
];

/** Le modèle est une paroisse à part : on l’ouvre, puis on règle les mêmes écrans que pour une paroisse. */
export default function CatalogueModelePage() {
  const navigate = useNavigate();
  const { setActiveParish } = useTenant();
  const { data, error, refetch } = useQuery({ queryKey: ['plateforme', 'modele'], queryFn: comptabiliteService.getCatalogueModele });
  const open = (to) => {
    const raw = { ...data, nom: NAME, isActive: true, active: true, isSystem: true };
    setActiveParish({ ...mapParoisseToTenant(raw), raw });
    navigate(to);
  };
  return (
    <div className="stack">
      <PageHeader title={NAME} subtitle="Ce que chaque nouvelle paroisse reçoit au départ. Elle peut ensuite tout changer." />
      {error ? <LoadError onRetry={refetch}>Impossible d’ouvrir le modèle.</LoadError> : null}
      {!data && !error ? <p className="muted">Chargement…</p> : null}
      {data ? (
        <ul className="rows">
          {SECTIONS.map((section) => (
            <li key={section.to}>
              <button type="button" className="row-link" onClick={() => open(section.to)}><span><strong>{section.label}</strong><small>{section.hint}</small></span><Chevron /></button>
            </li>
          ))}
        </ul>
      ) : null}
      <p className="muted">Les paroisses déjà en service gardent leurs réglages.</p>
    </div>
  );
}
