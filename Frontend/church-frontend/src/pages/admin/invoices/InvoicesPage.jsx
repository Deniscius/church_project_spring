import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import Pager from '../../../components/ui/Pager';
import ViewTabs from '../../../components/ui/ViewTabs';
import { ROUTES } from '../../../constants/routes';
import { useTenant } from '../../../hooks/useTenant';
import { invoiceService } from '../../../services/invoice.service';
import { mapFactureToInvoiceRow } from '../../../utils/apiMappers';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { paymentStatusLabel } from '../../../utils/statusMapper';

const SIZE = 20;
const TABS = [
  { value: 'toutes', label: 'Toutes', keep: () => true },
  { value: 'payees', label: 'Payées', keep: (row) => row.status === 'PAYE' },
  { value: 'a-payer', label: 'À payer', keep: (row) => row.status !== 'PAYE' },
];
const sum = (rows, key) => rows.reduce((total, row) => total + (row[key] || 0), 0);

export default function InvoicesPage() {
  const { activeParish } = useTenant();
  const [tab, setTab] = useState('toutes');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['factures', 'paroisse', activeParish?.id],
    queryFn: ({ signal }) => invoiceService.listForParish(activeParish.id, { signal }),
    enabled: Boolean(activeParish?.id),
  });

  const all = (data || []).map(mapFactureToInvoiceRow);
  const paid = all.filter((row) => row.status === 'PAYE');
  const term = search.trim().toLocaleLowerCase('fr');
  const rows = all.filter(TABS.find((item) => item.value === tab).keep).filter((row) => !term
    || [row.number, row.trackingCode, row.applicant, row.intention, row.transactionId].some((field) => String(field ?? '').toLocaleLowerCase('fr').includes(term)));

  return (
    <div className="stack">
      <PageHeader title="Factures" />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les factures.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data ? (
        <>
          <div className="sums">
            <div className="sum"><p>Revient à la paroisse</p><strong>{formatCurrency(sum(paid, 'netAmount'))}</strong></div>
            <div className="sum"><p>Reste à payer par les fidèles</p><strong>{formatCurrency(sum(all, 'amount') - sum(paid, 'amount'))}</strong></div>
          </div>
          <ViewTabs label="Factures affichées" options={TABS} value={tab} onChange={(value) => { setTab(value); setPage(0); }} />
          <div className="form-field">
            <label htmlFor="invoice-search">Retrouver une facture</label>
            <input id="invoice-search" type="search" className="input" autoComplete="off" aria-describedby="invoice-search-hint" value={search} onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
            <small id="invoice-search-hint">Nom, numéro de facture ou code de suivi</small>
          </div>
          {rows.length ? (
            <ul className="rows">
              {rows.slice(page * SIZE, (page + 1) * SIZE).map((row) => (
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
          ) : <p className="muted" role="status">{all.length ? 'Aucune facture ne correspond.' : 'Aucune facture pour l’instant. Elles se créent avec les demandes.'}</p>}
          <Pager data={{ totalElements: rows.length, size: SIZE }} page={page} onChange={setPage} />
        </>
      ) : null}
    </div>
  );
}
