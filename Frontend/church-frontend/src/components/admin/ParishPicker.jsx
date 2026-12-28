import React from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../hooks/useAuth';
import { useTenant } from '../../hooks/useTenant';
import AppSelect from '../ui/AppSelect';
import { ROUTES } from '../../constants/routes';

/** Choix de la paroisse : équipe de la plateforme, ou personne rattachée à plusieurs paroisses. */
export default function ParishPicker({ onPicked }) {
  const navigate = useNavigate();
  const { user } = useAuth();
  const { activeParish, parishOptions, setActiveParish, isIntervening } = useTenant();
  const isPlatformStaff = user?.isGlobal === true;

  if (parishOptions.length <= (isPlatformStaff ? 0 : 1)) return null;

  const active = activeParish?.isSystem ? null : activeParish;
  const options = active?.id && !parishOptions.some((parish) => parish.id === active.id)
    ? [active, ...parishOptions]
    : parishOptions;

  const pick = (id) => {
    const next = options.find((parish) => parish.id === id) || null;
    if (!next && !isPlatformStaff) return;
    setActiveParish(next);
    onPicked?.();
    if (!isPlatformStaff) return;
    if (next) navigate(ROUTES.DASHBOARD);
    else navigate(user.role === 'SUPER_ADMIN' ? ROUTES.PARISHES : ROUTES.PLATFORM_DEMANDES);
  };

  return (
    <div className="side-parish">
      <label htmlFor="side-parish">{isPlatformStaff ? 'Aider une paroisse' : 'Paroisse'}</label>
      <AppSelect
        id="side-parish"
        value={active?.id || ''}
        onChange={pick}
        searchable={options.length > 7}
        searchPlaceholder="Nom ou ville"
        placeholder="Choisir…"
        options={[
          ...(isIntervening ? [{ value: '', label: 'Revenir à la plateforme' }] : []),
          ...options.map((parish) => ({
            value: parish.id,
            label: [parish.name, parish.city].filter(Boolean).join(', '),
          })),
        ]}
      />
    </div>
  );
}
