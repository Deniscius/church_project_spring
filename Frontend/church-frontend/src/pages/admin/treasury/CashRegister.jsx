import React, { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import LoadError from '../../../components/ui/LoadError';
import Pager from '../../../components/ui/Pager';
import { paymentService } from '../../../services/payment.service';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';

const SIZE = 20;

/** Espèces reçues au guichet, de la plus récente à la plus ancienne. */
export default function CashRegister({ parishId }) {
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['caisse', parishId],
    queryFn: () => paymentService.resumeCaisse(parishId),
  });
  if (error) return <LoadError onRetry={refetch}>Impossible d’afficher la caisse.</LoadError>;
  if (isLoading) return <p className="muted">Chargement…</p>;

  const term = search.trim().toLocaleLowerCase('fr');
  const all = [...(data.encaissements || [])].sort((a, b) => String(b.dateEncaissement).localeCompare(String(a.dateEncaissement)));
  const rows = term
    ? all.filter((line) => [line.fidele, line.codeSuivie, line.encaisseurNom, line.intention, line.montant].some((field) => String(field ?? '').toLocaleLowerCase('fr').includes(term)))
    : all;

  return (
    <>
      <div className="sums">
        <div className="sum"><p>Reçu aujourd’hui</p><strong>{formatCurrency(data.totalDuJour)}</strong></div>
        <div className="sum"><p>Reçu ce mois-ci</p><strong>{formatCurrency(data.totalDuMois)}</strong></div>
        <div className="sum"><p>Depuis le début</p><strong>{formatCurrency(data.total)}</strong></div>
      </div>
      {all.length ? (
        <>
          <div className="form-field">
            <label htmlFor="cash-search">Rechercher</label>
            <input id="cash-search" type="search" className="input" autoComplete="off" aria-describedby="cash-search-hint" value={search} onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
            <small id="cash-search-hint">Nom, code de suivi ou personne qui a encaissé</small>
          </div>
          {rows.length ? (
            <ul className="rows">
              {rows.slice(page * SIZE, (page + 1) * SIZE).map((line) => (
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
          <Pager data={{ totalElements: rows.length, size: SIZE }} page={page} onChange={setPage} />
        </>
      ) : <p className="muted" role="status">Aucune espèce encaissée pour l’instant. Pour encaisser, ouvrez la demande du fidèle.</p>}
    </>
  );
}
