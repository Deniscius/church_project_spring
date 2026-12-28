import React, { useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import SubscriptionCard from '../../../components/admin/SubscriptionCard';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES, routePath } from '../../../constants/routes';
import { useParishAccesses, usePlatformSave, useSubscriptions } from '../../../hooks/queries/usePlatform';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { parishService } from '../../../services/parish.service';
import { mapParoisseToTenant } from '../../../utils/apiMappers';
import { formatRole } from '../../../utils/roleMapper';

function People({ parishId, open }) {
  const { data = [] } = useParishAccesses();
  const people = data.filter((access) => access.paroissePublicId === parishId);
  return (
    <section aria-labelledby="people-title">
      <div className="section-head">
        <h2 id="people-title">Personnes de la paroisse</h2>
        {open ? <Link className="text-action" to={ROUTES.USER_CREATE} state={{ parishId }}>Ajouter une personne</Link> : null}
      </div>
      {people.length ? (
        <ul className="rows">
          {people.map((access) => (
            <li key={access.publicId}>
              <Link className="row-link row-link--wide" to={routePath(ROUTES.USER_EDIT, { id: access.userPublicId })}>
                <span>
                  <strong>{[access.userPrenom, access.userNom].filter(Boolean).join(' ') || access.username}</strong>
                  <small>{[access.userTelephone, access.userEmail].filter(Boolean).join(', ') || 'Ni téléphone ni e-mail'}</small>
                </span>
                <span className="row-side row-state">{formatRole(access.userRole)}</span>
                <span className={`row-side${access.active && access.userActive ? '' : ' due'}`}>{access.active && access.userActive ? '' : 'Accès bloqué'}</span>
                <Chevron />
              </Link>
            </li>
          ))}
        </ul>
      ) : <p className="muted">Personne pour l’instant.</p>}
      {open ? null : <p className="muted">Vous pourrez ajouter des personnes quand l’accès de la paroisse sera ouvert.</p>}
    </section>
  );
}

function Parish({ parish }) {
  const navigate = useNavigate();
  const { has } = usePermissions();
  const canEdit = has(PERMISSIONS.PARISH_MANAGE);
  const subscriptions = useSubscriptions();
  const save = usePlatformSave();
  const [removing, setRemoving] = useState(false);
  const bank = [parish.titulaireCompte, parish.nomBanque, parish.ibanOrRib].filter(Boolean);

  return (
    <>
      {subscriptions.error ? <LoadError onRetry={subscriptions.refetch}>Impossible d’afficher l’abonnement.</LoadError> : null}
      {subscriptions.data ? (
        <SubscriptionCard
          parish={{ id: parish.publicId, name: parish.nom, active: parish.isActive !== false }}
          subscription={subscriptions.data.find((row) => row.paroissePublicId === parish.publicId)}
        />
      ) : null}
      <section className="card" aria-labelledby="contact-title">
        <div className="section-head">
          <h2 id="contact-title">Coordonnées</h2>
          {canEdit ? <Link className="text-action" to={routePath(ROUTES.PARISH_EDIT, { id: parish.publicId })}>Modifier</Link> : null}
        </div>
        <dl className="facts">
          <div><dt>Doyenné</dt><dd>{parish.doyenneNom}</dd></div>
          <div><dt>Adresse</dt><dd>{parish.adresse}</dd></div>
          <div><dt>Téléphone</dt><dd>{parish.telephone ? <a className="linkish" href={`tel:${parish.telephone}`}>{parish.telephone}</a> : 'Non renseigné'}</dd></div>
          <div><dt>E-mail</dt><dd>{parish.email ? <a className="linkish" href={`mailto:${parish.email}`}>{parish.email}</a> : 'Non renseigné'}</dd></div>
          <div><dt>Compte bancaire</dt><dd>{bank.length ? bank.map((line) => <div key={line}>{line}</div>) : 'Non renseigné'}</dd></div>
        </dl>
      </section>
      {has(PERMISSIONS.PARISH_ACCESS_MANAGE) && has(PERMISSIONS.USER_MANAGE) ? <People parishId={parish.publicId} open={parish.isActive !== false} /> : null}
      {canEdit ? <div><button type="button" className="text-action danger" onClick={() => { save.reset(); setRemoving(true); }}>Retirer cette paroisse</button></div> : null}
      <AppDialog
        open={removing}
        danger
        title={`Retirer ${parish.nom} ?`}
        confirmLabel="Oui, retirer"
        cancelLabel="Revenir"
        busy={save.isPending}
        onCancel={() => setRemoving(false)}
        onConfirm={() => save.mutate(() => parishService.delete(parish.publicId), () => navigate(ROUTES.PARISHES, { state: { info: `${parish.nom} n’est plus dans la liste.` } }))}
      >
        <p>Elle disparaît du site et son équipe ne peut plus se connecter. Ses demandes et ses comptes sont gardés.</p>
        {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      </AppDialog>
    </>
  );
}

/** Tout ce que la plateforme sait d’une paroisse, sur une seule page. */
export default function ParishPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { state: arrival } = useLocation();
  const { setActiveParish } = useTenant();
  const { data: parish, error, refetch } = useQuery({ queryKey: ['fiche', 'paroisse', id], queryFn: () => parishService.getById(id), refetchOnWindowFocus: false });
  const active = parish?.isActive !== false;

  return (
    <div className="stack">
      <PageHeader
        title={parish?.nom || 'Paroisse'}
        actions={parish ? <AppButton variant={active ? 'primary' : 'secondary'} onClick={() => { setActiveParish(mapParoisseToTenant(parish)); navigate(ROUTES.DASHBOARD); }}>Ouvrir son espace</AppButton> : null}
      />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher cette paroisse.</LoadError> : null}
      {!parish && !error ? <p className="muted">Chargement…</p> : null}
      {parish ? <Parish key={id} parish={parish} /> : null}
    </div>
  );
}
