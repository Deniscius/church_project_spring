import React, { useState } from 'react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import LoadError from '../../../components/ui/LoadError';
import Pager from '../../../components/ui/Pager';
import { useDebouncedValue } from '../../../hooks/useDebouncedValue';
import { paymentService } from '../../../services/payment.service';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import CashDrawers from './CashDrawers';

/** Espèces reçues au guichet, de la plus récente à la plus ancienne. */
export default function CashRegister({ parishId }) {
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const filters = { q: useDebouncedValue(search.trim()), page };
  const { data, isLoading, isPlaceholderData, error, refetch } = useQuery({
    queryKey: ['caisse', parishId, filters],
    queryFn: ({ signal }) => paymentService.pageCaisse(parishId, { ...filters, signal }),
    placeholderData: keepPreviousData,
  });
  if (error) return <LoadError onRetry={refetch}>Impossible d’afficher la caisse.</LoadError>;
  if (isLoading) return <p className="muted">Chargement…</p>;

  const rows = data.encaissements?.content || [];

  return (
    <>
      <CashDrawers parishId={parishId} />
      <h2>Espèces encaissées</h2>
      <div className="sums">
        <div className="sum"><p>Reçu aujourd’hui</p><strong>{formatCurrency(data.totalDuJour)}</strong></div>
        <div className="sum"><p>Reçu ce mois-ci</p><strong>{formatCurrency(data.totalDuMois)}</strong></div>
        <div className="sum"><p>Depuis le début</p><strong>{formatCurrency(data.total)}</strong></div>
      </div>
      {data.nombre ? (
        <>
          <div className="form-field">
            <label htmlFor="cash-search">Rechercher</label>
            <input id="cash-search" type="search" className="input" autoComplete="off" aria-describedby="cash-search-hint" value={search} onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
            <small id="cash-search-hint">Nom, code de suivi ou personne qui a encaissé</small>
          </div>
          {rows.length ? (
            <ul className="rows" aria-busy={isPlaceholderData}>
              {rows.map((line) => (
                <li key={line.publicId} className="row-item">
                  <div>
                    <p>{line.fidele}</p>
                    <small>
                      {majuscule(formatJour(line.dateEncaissement))}, {formatHeure(String(line.dateEncaissement).slice(11, 16))}
                      {line.encaisseurNom ? `, reçu par ${line.encaisseurNom}` : ''}
                    </small>
                    {line.codeSuivie ? <small>{line.codeSuivie}</small> : null}
                  </div>
                  <strong>{formatCurrency(line.montant)}</strong>
                </li>
              ))}
            </ul>
          ) : <p className="muted" role="status">Aucun encaissement ne correspond.</p>}
          <Pager data={data.encaissements} page={page} busy={isPlaceholderData} onChange={setPage} />
        </>
      ) : <p className="muted" role="status">Aucune espèce encaissée pour l’instant. Pour encaisser, ouvrez la demande du fidèle.</p>}
    </>
  );
}
