import React, { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import PageHeader from '../../../components/ui/PageHeader';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import Pager from '../../../components/ui/Pager';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PAYMENT_MODES, paymentModeLabel } from '../../../constants/paymentModes';
import { ROUTES } from '../../../constants/routes';
import { useParishListe } from '../../../hooks/queries/useParishDemandes';
import { useDebouncedValue } from '../../../hooks/useDebouncedValue';
import { useTenant } from '../../../hooks/useTenant';
import { demandeDates } from '../../../utils/demandeState';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { formatFideleName } from '../../../utils/personName';

const TABS = [
  { value: 'recus', label: 'Reçus', paiement: 'PAYE', empty: 'Aucun paiement reçu.' },
  { value: 'a-encaisser', label: 'À encaisser', statut: 'VALIDEE', paiement: 'NON_PAYE', empty: 'Tout est payé.' },
  { value: 'en-cours', label: 'En cours', paiement: 'EN_ATTENTE', empty: 'Aucun paiement en ligne en cours.' },
  { value: 'echoues', label: 'Échoués', paiement: 'ECHOUE', empty: 'Aucun paiement échoué.' },
];

export default function PaymentsPage() {
  const { activeParish } = useTenant();
  const [params, setParams] = useSearchParams();
  const [page, setPage] = useState(0);
  const [mode, setMode] = useState('');
  const [search, setSearch] = useState('');
  const term = useDebouncedValue(search.trim());
  const tab = TABS.find((item) => item.value === params.get('vue')) || TABS[0];

  const list = useParishListe(activeParish?.id, {
    vue: 'TOUTES', statut: tab.statut, paiement: tab.paiement, mode, q: term, page, size: 20,
  });
  const rows = list.data?.content || [];
  const narrow = (setter) => (event) => { setter(event.target.value); setPage(0); };
  const received = tab.value === 'recus';

  return (
    <div className="stack">
      <PageHeader title="Paiements" />
      <ViewTabs
        label="Paiements affichés"
        options={TABS}
        value={tab.value}
        onChange={(value) => { setPage(0); setParams({ vue: value }, { replace: true }); }}
      />
      <div className="filter-line">
        <div className="form-field">
          <label htmlFor="payments-search">Rechercher</label>
          <input id="payments-search" type="search" className="input" autoComplete="off" aria-describedby="payments-search-hint" value={search} onChange={narrow(setSearch)} />
          <small id="payments-search-hint">Nom, code de suivi ou numéro de transaction</small>
        </div>
        <div className="form-field">
          <label htmlFor="payments-mode">Payé par</label>
          <select id="payments-mode" className="select" value={mode} onChange={narrow(setMode)}>
            <option value="">Tous les moyens</option>
            {Object.keys(PAYMENT_MODES).map((key) => (
              <option key={key} value={key}>{key === 'ESPECES' ? 'Espèces' : PAYMENT_MODES[key]}</option>
            ))}
          </select>
        </div>
      </div>

      {list.error ? <LoadError onRetry={list.refetch}>Impossible d’afficher les paiements.</LoadError> : null}
      {list.isLoading ? <p className="muted">Chargement…</p> : null}
      {list.isLoading || list.error ? null : rows.length ? (
        <ul className="rows" aria-busy={list.isPlaceholderData}>
          {rows.map((demande) => (
            <li key={demande.publicId}>
              <Link className="row-link row-link--wide" to={`${ROUTES.REQUESTS}/${demande.publicId}`} state={{ from: ROUTES.PAYMENTS }}>
                <span>
                  <strong>{formatFideleName(demande.prenomFidele, demande.nomFidele)}</strong>
                  <small>{demande.modePaiement === 'ESPECES' ? 'Espèces' : paymentModeLabel(demande.modePaiement, demande.typePaiementLibelle)}</small>
                </span>
                <span className="row-side row-when">
                  {received ? majuscule(formatJour(demande.dateDetailsPaiement)) : demandeDates(demande)}
                </span>
                <span className={`row-side row-amount${tab.value === 'a-encaisser' ? ' due' : ''}`}>{formatCurrency(demande.montant)}</span>
                <Chevron />
              </Link>
            </li>
          ))}
        </ul>
      ) : (
        <p className="muted" role="status">{term || mode ? 'Aucun paiement ne correspond à cette recherche.' : tab.empty}</p>
      )}
      <Pager data={list.data} page={page} onChange={setPage} busy={list.isPlaceholderData} />
    </div>
  );
}
