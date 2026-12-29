import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import Pager from '../../../components/ui/Pager';
import ViewTabs from '../../../components/ui/ViewTabs';
import { ROUTES } from '../../../constants/routes';
import { useDebouncedValue } from '../../../hooks/useDebouncedValue';
import { useTenant } from '../../../hooks/useTenant';
import { invoiceService } from '../../../services/invoice.service';
import { mapFactureToInvoiceRow } from '../../../utils/apiMappers';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { paymentStatusLabel } from '../../../utils/statusMapper';

const TABS = [
  { value: 'toutes', label: 'Toutes' },
  { value: 'payees', label: 'Payées', payees: true },
  { value: 'a-payer', label: 'À payer', payees: false },
];

export default function InvoicesPage() {
  const { activeParish } = useTenant();
  const [tab, setTab] = useState('toutes');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const filters = { payees: TABS.find((item) => item.value === tab).payees, q: useDebouncedValue(search.trim()), page };
  const { data, isLoading, isPlaceholderData, error, refetch } = useQuery({
    queryKey: ['factures', 'paroisse', activeParish?.id, filters],
    queryFn: ({ signal }) => invoiceService.listForParish(activeParish.id, { ...filters, signal }),
    enabled: Boolean(activeParish?.id),
    placeholderData: keepPreviousData,
  });
  const rows = (data?.factures?.content || []).map(mapFactureToInvoiceRow);
  const filtered = tab !== 'toutes' || Boolean(filters.q);

  return (
    <div className="stack">
      <PageHeader title="Factures" />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les factures.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data ? (
        <>
          <div className="sums">
            <div className="sum"><p>Revient à la paroisse</p><strong>{formatCurrency(data.revientParoisse)}</strong></div>
            <div className="sum"><p>Reste à payer par les fidèles</p><strong>{formatCurrency(data.resteAPayer)}</strong></div>
          </div>
          <ViewTabs label="Factures affichées" options={TABS} value={tab} onChange={(value) => { setTab(value); setPage(0); }} />
          <div className="form-field">
            <label htmlFor="invoice-search">Retrouver une facture</label>
            <input id="invoice-search" type="search" className="input" autoComplete="off" aria-describedby="invoice-search-hint" value={search} onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
            <small id="invoice-search-hint">Nom, numéro de facture ou code de suivi</small>
          </div>
          {rows.length ? (
            <ul className="rows" aria-busy={isPlaceholderData}>
              {rows.map((row) => (
                <li key={row.id}>
                  <Link className="row-link row-link--wide" to={`${ROUTES.INVOICES}/${row.id}`}>
                    <span><strong>{row.applicant}</strong><small>{row.number}</small></span>
                    <span className="row-side row-when">{majuscule(formatJour(row.issuedAt))}</span>
                    <span className={`row-side row-amount${row.status === 'PAYE' ? '' : ' due'}`}>
                      {formatCurrency(row.amount)}<small>{paymentStatusLabel(row.status)}</small>
                    </span>
                    <Chevron />
                  </Link>
                </li>
              ))}
            </ul>
          ) : <p className="muted" role="status">{filtered ? 'Aucune facture ne correspond.' : 'Aucune facture pour l’instant. Elles se créent avec les demandes.'}</p>}
          <Pager data={data.factures} page={page} busy={isPlaceholderData} onChange={setPage} />
        </>
      ) : null}
    </div>
  );
}
