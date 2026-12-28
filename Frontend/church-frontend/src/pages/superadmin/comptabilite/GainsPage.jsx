import React, { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import AppAlert from '../../../components/ui/AppAlert';
import AppButton from '../../../components/ui/AppButton';
import AppLoading from '../../../components/ui/AppLoading';
import PageHeader from '../../../components/ui/PageHeader';
import { paymentService } from '../../../services/payment.service';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, formatPart, majuscule } from '../../../utils/formatDate';
import './GainsPage.css';

const pad = (value) => String(value).padStart(2, '0');

function currentMonth() {
  const now = new Date();
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}`;
}

function shiftMonth(month, delta) {
  const [year, number] = month.split('-').map(Number);
  const date = new Date(year, number - 1 + delta, 1);
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}`;
}

const requests = (count) => `${count.toLocaleString('fr-FR')} demande${count > 1 ? 's' : ''}`;

function Lines({ id, title, rows }) {
  return (
    <section className="card" aria-labelledby={id}>
      <h2 id={id}>{title}</h2>
      <ul className="gains-lines">
        {rows.map((row) => (
          <li key={row.key}>
            <span>{row.label}<small className="muted">{requests(row.nombre)}</small></span>
            <strong>{formatCurrency(row.montant)}</strong>
          </li>
        ))}
      </ul>
    </section>
  );
}

/** Ce que la plateforme a gagné sur les demandes payées en ligne. */
export default function GainsPage() {
  const [month, setMonth] = useState(currentMonth);
  const { data, error, isPending, isFetching, refetch } = useQuery({
    queryKey: ['comptabilite', 'gains', month],
    queryFn: () => paymentService.platformEarnings(month),
    staleTime: 30_000,
  });
  const monthName = majuscule(formatPart(`${month}-01`, { month: 'long', year: 'numeric' }));

  return (
    <div className="stack gains">
      <PageHeader title="Mes gains" subtitle="Votre part sur chaque demande payée en ligne." />

      <div className="gains-month" role="group" aria-label="Mois affiché">
        <button type="button" className="btn btn-secondary" onClick={() => setMonth(shiftMonth(month, -1))}>
          Mois précédent
        </button>
        <strong aria-live="polite">{monthName}</strong>
        <button
          type="button"
          className="btn btn-secondary"
          disabled={month >= currentMonth()}
          onClick={() => setMonth(shiftMonth(month, 1))}
        >
          Mois suivant
        </button>
      </div>

      {isPending ? <AppLoading message="Calcul de vos gains…" /> : null}
      {error ? (
        <div className="card stack">
          <AppAlert>Vos gains n’ont pas pu être lus. {error.message}</AppAlert>
          <div><AppButton onClick={() => refetch()} loading={isFetching}>Réessayer</AppButton></div>
        </div>
      ) : null}

      {data && !error ? (
        <>
          <dl className="card gains-totals">
            <div className="gains-main">
              <dt>{monthName}</dt>
              <dd>{formatCurrency(data.duMois.montant)}<small className="muted">{requests(data.duMois.nombre)}</small></dd>
            </div>
            <div>
              <dt>Aujourd’hui</dt>
              <dd>{formatCurrency(data.aujourdhui.montant)}<small className="muted">{requests(data.aujourdhui.nombre)}</small></dd>
            </div>
            <div>
              <dt>Depuis le début</dt>
              <dd>{formatCurrency(data.depuisLeDebut.montant)}<small className="muted">{requests(data.depuisLeDebut.nombre)}</small></dd>
            </div>
          </dl>

          {data.duMois.nombre ? (
            <div className="gains-columns">
              <Lines
                id="gains-paroisses"
                title="Par paroisse"
                rows={data.paroisses.map((row) => ({ ...row, key: row.paroissePublicId, label: row.nom }))}
              />
              <Lines
                id="gains-jours"
                title="Par jour"
                rows={data.jours.map((row) => ({ ...row, key: row.date, label: majuscule(formatJour(row.date)) }))}
              />
            </div>
          ) : (
            <div className="empty-state" role="status">
              <h2>Aucun gain ce mois-ci</h2>
              <p>Votre part apparaît ici dès qu’une demande est payée en ligne.</p>
            </div>
          )}

          <p className="muted">Les espèces encaissées à la paroisse et les abonnements ne sont pas comptés ici.</p>
        </>
      ) : null}
    </div>
  );
}
