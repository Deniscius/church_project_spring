import React from 'react';
import { Link, Outlet } from 'react-router-dom';
import BrandLogo from '../components/ui/BrandLogo';
import '../styles/auth.css';

export default function AuthLayout() {
  return (
    <main className="auth-shell">
      <div className="auth-card">
        <Link to="/" className="auth-logo" aria-label="Missanye, retour au site"><BrandLogo size={96} alt="" /></Link>
        <Outlet />
      </div>
    </main>
  );
}
