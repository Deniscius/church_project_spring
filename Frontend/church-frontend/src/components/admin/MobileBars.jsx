import React from 'react';
import { NavLink } from 'react-router-dom';
import { useAdminNav } from '../../hooks/useAdminNav';
import { useUIStore } from '../../store/ui.context';
import BrandLogo from '../ui/BrandLogo';

/** En-tête du téléphone : où l’on est. */
export function MobileHeader() {
  const { placeName } = useAdminNav();
  return (
    <header className="mobile-head">
      <BrandLogo size={40} alt="" />
      <div><strong>Missanye</strong><span>{placeName}</span></div>
    </header>
  );
}

/** Barre du bas du téléphone : les écrans de tous les jours, puis tout le menu. */
export function MobileTabs() {
  const { main, toHandle } = useAdminNav();
  const { sidebarOpen, setSidebarOpen } = useUIStore();
  const close = () => setSidebarOpen(false);
  return (
    <nav className="mobile-tabs" aria-label="Accès rapide">
      {main.filter((item) => item.short).slice(0, 3).map((item) => (
        <NavLink key={item.to} to={item.to} onClick={close} className={({ isActive }) => (isActive && !sidebarOpen ? 'active' : undefined)}>
          <span>{item.short}{item.count && toHandle ? <b aria-label={`, ${toHandle} à traiter`}>{toHandle}</b> : null}</span>
        </NavLink>
      ))}
      <button type="button" aria-expanded={sidebarOpen} className={sidebarOpen ? 'active' : undefined} onClick={() => setSidebarOpen(!sidebarOpen)}>
        Menu
      </button>
    </nav>
  );
}
