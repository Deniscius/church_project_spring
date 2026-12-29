import React, { useMemo } from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import LoadState from '../../components/public/LoadState';
import { ROUTES } from '../../constants/routes';
import { catalogueQuery } from '../../services/http/catalogue';
import { formatCurrency } from '../../utils/formatCurrency';

const INCLUDED = [
  'Les demandes de messe, reçues et suivies au même endroit',
  'Les paiements et les reçus au nom de la paroisse',
  'Les horaires et les feuilles d’intentions',
  'Un accès pour chaque membre de l’équipe',
  'La comptabilité des demandes',
];

const FAQ = [
  {
    question: 'Les fonctionnalités changent-elles selon la formule ?',
    answer:
      'Non. Les formules actuelles se distinguent par leur durée et leur prix. Vous choisissez surtout la période d’abonnement qui convient à votre paroisse.',
  },
  {
    question: 'Doit-on payer au moment de l’inscription ?',
    answer:
      'Non. Le dossier de la paroisse est d’abord transmis et vérifié. Le paiement intervient après validation, avant l’activation de l’espace paroisse.',
  },
  {
    question: 'Peut-on changer de formule ?',
    answer:
      'Oui. La formule peut être revue au renouvellement afin d’adapter la durée d’abonnement aux besoins de la paroisse.',
  },
  {
    question: 'Que se passe-t-il après l’inscription ?',
    answer:
      'Missanye vérifie les informations et les documents transmis. Après approbation et règlement, l’espace paroisse peut être activé pour l’équipe autorisée.',
  },
];

function durationLabel(months) {
  if (months === 1) return '1 mois';
  if (months === 12) return '1 an';
  return `${months} mois`;
}

function normalizePlan(plan) {
  const durationMonths = Math.max(Number(plan?.dureeMois) || 1, 1);
  const price = Math.max(Number(plan?.montantXof) || 0, 0);
  return {
    id: plan?.publicId || plan?.code,
    code: String(plan?.code || ''),
    name: plan?.nom || String(plan?.code || 'Formule'),
    description: plan?.description || '',
    price,
    durationMonths,
    monthlyEquivalent: Math.round(price / durationMonths),
    featured: Boolean(plan?.featured),
    displayOrder: Number(plan?.ordreAffichage) || 0,
  };
}

function savingsPercent(plan, monthlyReference) {
  if (!monthlyReference || monthlyReference.durationMonths !== 1 || plan.durationMonths <= 1) return 0;
  if (monthlyReference.price <= 0 || plan.price <= 0) return 0;
  const referenceTotal = monthlyReference.price * plan.durationMonths;
  if (plan.price >= referenceTotal) return 0;
  return Math.round(((referenceTotal - plan.price) / referenceTotal) * 100);
}

export default function OffersPage() {
  const {
    data,
    isLoading,
    isError,
    refetch,
    isFetching,
  } = useQuery({
    queryKey: ['plans-saas', 'public', 'offers'],
    queryFn: catalogueQuery('/plans-saas/public'),
    staleTime: 5 * 60_000,
  });

  const plans = useMemo(
    () => (Array.isArray(data) ? data : [])
      .map(normalizePlan)
      .filter((plan) => plan.code && plan.price > 0)
      .sort((a, b) => a.displayOrder - b.displayOrder),
    [data]
  );

  const monthlyReference = useMemo(
    () => plans.find((plan) => plan.durationMonths === 1) || null,
    [plans]
  );

  return (
    <div className="site-width page">
      <h1>Offres et tarifs</h1>
      <p className="page-lead">
        Toutes les formules donnent accès aux mêmes outils. Seule la durée change.
      </p>

      {isLoading || isError ? (
        <LoadState loading={isLoading || isFetching} what="les formules" onRetry={refetch} />
      ) : null}
      {!isLoading && !isError && !plans.length ? (
        <p role="status">Les tarifs ne sont pas disponibles pour le moment. Vous pouvez déjà inscrire votre paroisse.</p>
      ) : null}

      {plans.length ? (
        <ul className="offer-list">
          {plans.map((plan) => {
            const saving = savingsPercent(plan, monthlyReference);
            return (
              <li key={plan.id || plan.code}>
                <div>
                  <h2>{plan.name}</h2>
                  <p className="muted">
                    {durationLabel(plan.durationMonths)}
                    {plan.featured ? ', la formule recommandée' : ''}
                  </p>
                </div>
                <div className="offer-price">
                  <strong>{formatCurrency(plan.price)}</strong>
                  {plan.durationMonths > 1 ? (
                    <p className="muted">
                      soit {formatCurrency(plan.monthlyEquivalent)} par mois
                      {saving > 0 ? `, ${saving} % de moins` : ''}
                    </p>
                  ) : null}
                </div>
              </li>
            );
          })}
        </ul>
      ) : null}

      <div className="page-actions">
        <Link className="btn btn-primary" to={ROUTES.PARISH_REGISTRATION}>Inscrire ma paroisse</Link>
        <p className="muted">Rien à payer aujourd’hui : nous vérifions d’abord votre dossier.</p>
      </div>

      <section className="page-part">
        <h2>Ce que votre paroisse peut faire</h2>
        <ul className="plain-list">
          {INCLUDED.map((item) => <li key={item}>{item}</li>)}
        </ul>
      </section>

      <section className="page-part">
        <h2>Questions fréquentes</h2>
        {FAQ.map((item) => (
          <details key={item.question} className="question">
            <summary>{item.question}</summary>
            <p>{item.answer}</p>
          </details>
        ))}
      </section>
    </div>
  );
}
