import React, { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import LoadError from '../../../components/ui/LoadError';
import MonthNav from '../../../components/ui/MonthNav';
import PageHeader from '../../../components/ui/PageHeader';
import ViewTabs from '../../../components/ui/ViewTabs';
import { paymentService } from '../../../services/payment.service';
import { parishTodayIso } from '../../../utils/parishCalendar';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';

const requests = (count) => `${count.toLocaleString('fr-FR')} demande${count > 1 ? 's' : ''}`;

function Sum({ label, value }) {
  return <div className="sum"><p>{label}</p><strong>{formatCurrency(value.montant)}</strong><p className="muted">{requests(value.nombre)}</p></div>;
}

/** Ce que la plateforme a gagné sur les demandes payées en ligne. */
export default function GainsPage() {
  const current = parishTodayIso().slice(0, 7);
  const [month, setMonth] = useState(current);
  const [view, setView] = useState('paroisses');
  const { data, error, isPending, refetch } = useQuery({
    queryKey: ['comptabilite', 'gains', month],
    queryFn: () => paymentService.platformEarnings(month),
    staleTime: 30_000,
  });
  const rows = view === 'jours'
    ? (data?.jours || []).map((row) => ({ ...row, key: row.date, label: majuscule(formatJour(row.date)) }))
    : (data?.paroisses || []).map((row) => ({ ...row, key: row.paroissePublicId, label: row.nom }));

  return (
    <div className="stack">
      <PageHeader title="Mes gains" subtitle="Votre part sur chaque demande payée en ligne" />
      <MonthNav month={month} max={current} onChange={setMonth} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher vos gains.</LoadError> : null}
      {isPending ? <p className="muted">Chargement…</p> : null}
      {data ? (
        <>
          <div className="sums">
            <Sum label={month === current ? 'Ce mois-ci' : 'Ce mois-là'} value={data.duMois} />
            <Sum label="Aujourd’hui" value={data.aujourdhui} />
            <Sum label="Depuis le début" value={data.depuisLeDebut} />
          </div>
          {data.duMois.nombre ? (
            <>
              <ViewTabs label="Détail du mois" options={[{ value: 'paroisses', label: 'Par paroisse' }, { value: 'jours', label: 'Par jour' }]} value={view} onChange={setView} />
              <ul className="rows">
                {rows.map((row) => (
                  <li key={row.key} className="row-item"><div><p><strong>{row.label}</strong></p><small>{requests(row.nombre)}</small></div><strong>{formatCurrency(row.montant)}</strong></li>
                ))}
              </ul>
            </>
          ) : <p role="status">Aucun gain ce mois-ci. Votre part apparaît dès qu’une demande est payée en ligne.</p>}
          {data.sms?.nombre ? (
            <p>{data.sms.nombre.toLocaleString('fr-FR')} SMS envoyés {month === current ? 'ce mois-ci' : 'ce mois-là'}, environ {formatCurrency(data.sms.coutEstime)} à déduire de vos gains.</p>
          ) : null}
          <p className="muted">Les espèces reçues à la paroisse et les abonnements ne sont pas comptés ici.</p>
        </>
      ) : null}
    </div>
  );
}
