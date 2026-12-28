import React, { useId, useState } from 'react';
import { Link, NavLink, useLocation } from 'react-router-dom';
import { useAdminNav } from '../../hooks/useAdminNav';
import { useAuth } from '../../hooks/useAuth';
import { usePermissions } from '../../hooks/usePermissions';
import { PERMISSIONS } from '../../constants/roles';
import { ROUTES } from '../../constants/routes';
import { formatRole } from '../../utils/roleMapper';
import { useUIStore } from '../../store/ui.context';
import AppIcon from '../ui/AppIcon';
import BrandLogo from '../ui/BrandLogo';
import Chevron from '../ui/Chevron';
import ThemeToggle from '../ui/ThemeToggle';
import ParishPicker from './ParishPicker';

const isUnder = (pathname, to) => pathname === to || pathname.startsWith(`${to}/`);

function NavGroup({ group, onNavigate }) {
  const { pathname } = useLocation();
  const listId = useId();
  const current = group.items.some((item) => isUnder(pathname, item.to));
  const [choice, setChoice] = useState(null);
  const open = choice ?? current;
  return (
    <div className="side-group">
      <button type="button" className="side-link side-toggle" aria-expanded={open} aria-controls={listId} onClick={() => setChoice(!open)}>
        <span>{group.label}</span>
        <Chevron />
      </button>
      <div id={listId} className="side-sub" hidden={!open}>
        {group.items.map((item) => (
          <NavLink key={item.to} to={item.to} className="side-link" onClick={onNavigate}>{item.label}</NavLink>
        ))}
      </div>
    </div>
  );
}

export default function Sidebar() {
  const { user, logout } = useAuth();
  const { has } = usePermissions();
  const { main, groups, toHandle, placeName } = useAdminNav();
  const { sidebarOpen, setSidebarOpen } = useUIStore();
  const close = () => setSidebarOpen(false);
  const fullName = [user?.prenom, user?.nom].filter(Boolean).join(' ') || user?.username || '';

  return (
    <aside className={`side${sidebarOpen ? ' is-open' : ''}`}>
      <div className="side-brand">
        <BrandLogo size={46} alt="" />
        <div>
          <strong>Missanye</strong>
          <span>{placeName}</span>
        </div>
        <button type="button" className="side-close" onClick={close} aria-label="Fermer le menu">
          <AppIcon name="close" size={24} />
        </button>
      </div>

      <ParishPicker onPicked={close} />

      <nav aria-label="Menu principal">
        {main.map((item) => (
          <NavLink key={item.to} to={item.to} className="side-link" onClick={close}>
            <span>{item.label}</span>
            {item.count && toHandle ? <b aria-label={`${toHandle} à traiter`}>{toHandle}</b> : null}
          </NavLink>
        ))}
        {groups.length ? <hr /> : null}
        {groups.map((group) => <NavGroup key={group.label} group={group} onNavigate={close} />)}
      </nav>

      <div className="side-user">
        <div className="side-user-name">
          {has(PERMISSIONS.PROFILE_READ)
            ? <Link to={ROUTES.PROFILE} onClick={close}>{fullName}</Link>
            : <strong>{fullName}</strong>}
          <span>{user ? formatRole(user.role) : ''}</span>
        </div>
        <ThemeToggle compact />
        <button type="button" className="linkish" onClick={logout}>Se déconnecter</button>
      </div>
    </aside>
  );
}
