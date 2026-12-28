import React from 'react';
import { Link, useLocation } from 'react-router-dom';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { useOffers } from '../../../hooks/queries/useParishSettings';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { formatCurrency } from '../../../utils/formatCurrency';
import { majuscule } from '../../../utils/formatDate';
import { describeDelay, freeNatures } from '../../../utils/offers';
import { describeDays } from '../../../utils/weekDays';

function Tariff({ tariff, canEdit }) {
  const several = Number(tariff.nombreCelebration) > 1;
  const content = (
    <>
      <span>
        <strong>{tariff.nomForfait}</strong>
        <small>
          {majuscule([several ? `${tariff.nombreCelebration} messes` : '', describeDays(tariff.joursCelebrationAutorises || [])].filter(Boolean).join(', '))}
          {tariff.isActive === false ? ', masqué' : ''}
        </small>
      </span>
      <span className="row-side row-amount">{formatCurrency(tariff.montantForfait)}</span>
    </>
  );
  return canEdit
    ? <Link className="row-link" to={`${ROUTES.PRICING}/${tariff.publicId}/modifier`}>{content}<Chevron /></Link>
    : <div className="row-link">{content}</div>;
}

/** Ce que les fidèles peuvent demander, et à quel prix. */
export default function OffersPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const { state: arrival } = useLocation();
  const { data, isLoading, error, refetch } = useOffers(activeParish?.id);
  const canEditTypes = has(PERMISSIONS.REQUEST_TYPE_MANAGE);
  const canEditPrices = has(PERMISSIONS.PRICING_MANAGE);

  return (
    <div className="stack">
      <PageHeader
        title="Messes et tarifs"
        subtitle="Ce que les fidèles peuvent demander, et à quel prix"
        actions={canEditTypes ? <Link className="btn btn-primary" to={ROUTES.REQUEST_TYPE_CREATE}>Ajouter une demande</Link> : null}
      />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les tarifs.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !data.length ? <p className="muted" role="status">Les fidèles ne peuvent encore rien demander. Ajoutez une première demande.</p> : null}
      {(data || []).map((type) => (
        <section key={type.publicId} aria-labelledby={`type-${type.publicId}`} className="offer">
          <div className="section-head">
            <h2 id={`type-${type.publicId}`}>{type.libelle}</h2>
            {canEditTypes ? <Link className="text-action" aria-label={`Modifier ${type.libelle}`} to={`${ROUTES.REQUEST_TYPES}/${type.publicId}/modifier`}>Modifier</Link> : null}
          </div>
          <p className="muted">
            {type.isActive === false ? 'Masquée aux fidèles. ' : ''}{describeDelay(type.delaiMinimumHeures)}.
          </p>
          {type.tariffs.length
            ? <ul className="rows">{type.tariffs.map((tariff) => <li key={tariff.publicId}><Tariff tariff={tariff} canEdit={canEditPrices} /></li>)}</ul>
            : <p className="due">Aucun tarif : les fidèles ne peuvent pas encore la choisir.</p>}
          {canEditPrices && freeNatures(type.tariffs).length ? <Link className="text-action" aria-label={`Ajouter un tarif, ${type.libelle}`} to={`${ROUTES.PRICING_CREATE}?type=${type.publicId}`}>Ajouter un tarif</Link> : null}
        </section>
      ))}
    </div>
  );
}
