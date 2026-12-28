import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import Pager from '../../../components/ui/Pager';
import ViewTabs from '../../../components/ui/ViewTabs';
import { ROUTES, routePath } from '../../../constants/routes';
import { useDebouncedValue } from '../../../hooks/useDebouncedValue';
import { useTenant } from '../../../hooks/useTenant';
import { requestService } from '../../../services/request.service';
import { demandeState } from '../../../utils/demandeState';
import { formatDateShort } from '../../../utils/formatDate';
import { formatFideleName } from '../../../utils/personName';

const SIZE = 20;

/** Les demandes de toutes les paroisses, pour répondre à une question ou contrôler. */
export default function PlatformDemandesPage() {
  const navigate = useNavigate();
  const { setActiveParish } = useTenant();
  const [search, setSearch] = useState('');
  const [archives, setArchives] = useState(false);
  const [page, setPage] = useState(0);
  const term = useDebouncedValue(search.trim());
  const { data, isLoading, isPlaceholderData, error, refetch } = useQuery({
    queryKey: ['demandes', 'plateforme', page, archives, term],
    queryFn: ({ signal }) => requestService.getAllPlatform({ page, size: SIZE, includeDeleted: archives, q: term, signal }),
    staleTime: 30_000,
    placeholderData: keepPreviousData,
  });
  const rows = data?.content || [];

  // La demande s’ouvre dans l’espace de sa paroisse.
  const open = (demande) => {
    if (demande.paroissePublicId) setActiveParish({ id: demande.paroissePublicId, name: demande.paroisseNom, isSystem: false });
    navigate(routePath(ROUTES.REQUEST_DETAILS, { id: demande.publicId }));
  };

  return (
    <div className="stack">
      <PageHeader title="Toutes les demandes" />
      <div className="form-field">
        <label htmlFor="platform-search">Retrouver une demande</label>
        <input id="platform-search" type="search" className="input" autoComplete="off" aria-describedby="platform-search-hint" value={search} onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
        <small id="platform-search-hint">Nom, téléphone, code de suivi ou référence de paiement, dans toutes les paroisses</small>
      </div>
      <ViewTabs label="Demandes affichées" options={[{ value: false, label: 'Sans les archives' }, { value: true, label: 'Avec les archives' }]} value={archives} onChange={(value) => { setArchives(value); setPage(0); }} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les demandes.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !rows.length ? <p className="muted" role="status">{term ? `Aucune demande trouvée pour « ${term} ».` : 'Aucune demande pour l’instant.'}</p> : null}
      <ul className="rows" aria-busy={isPlaceholderData}>
        {rows.map((demande) => {
          const state = demandeState(demande);
          return (
            <li key={demande.publicId}>
              <button type="button" className="row-link row-link--wide" onClick={() => open(demande)}>
                <span><strong>{formatFideleName(demande.prenomFidele, demande.nomFidele)}</strong><small>{demande.paroisseNom}</small></span>
                <span className="row-side row-when">Reçue le {formatDateShort(demande.createdAt)}</span>
                <span className="row-side row-state">{state.label}{demande.deletedAt ? <small>{formatDateShort(demande.deletedAt)}{demande.deletedByNom ? `, par ${demande.deletedByNom}` : ''}</small> : null}</span>
                <Chevron />
              </button>
            </li>
          );
        })}
      </ul>
      <Pager data={data} page={page} onChange={setPage} busy={isPlaceholderData} />
    </div>
  );
}
