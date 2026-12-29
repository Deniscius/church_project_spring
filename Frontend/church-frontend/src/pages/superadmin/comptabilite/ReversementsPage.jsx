import React, { useState } from 'react';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PERMISSIONS } from '../../../constants/roles';
import { usePayouts, usePlatformSave } from '../../../hooks/queries/usePlatform';
import { usePermissions } from '../../../hooks/usePermissions';
import { comptabiliteService } from '../../../services/inscription.service';
import { copyText } from '../../../utils/clipboard';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour } from '../../../utils/formatDate';

const VIEWS = [
  { value: 'EN_ATTENTE', label: 'À faire', empty: 'Aucun virement à faire. Une demande arrive ici quand une paroisse la fait depuis sa trésorerie.' },
  { value: 'PAYE', label: 'Faits', empty: 'Aucun virement fait pour l’instant.' },
  { value: 'REJETE', label: 'Refusés', empty: 'Aucun virement refusé.' },
];
const STATES = { EN_ATTENTE: 'À faire', PAYE: 'Fait', REJETE: 'Refusé' };

function Copy({ value }) {
  const [copied, setCopied] = useState(false);
  return <button type="button" className="text-action" onClick={async () => setCopied(await copyText(value))}>{copied ? 'Copié' : 'Copier'}</button>;
}

function PayoutDialog({ payout, canExecute, onClose, onDone }) {
  const [refusing, setRefusing] = useState(false);
  const [text, setText] = useState('');
  const [problem, setProblem] = useState('');
  const save = usePlatformSave();
  const editable = canExecute && payout.statut === 'EN_ATTENTE';
  const switchTo = (next) => { save.reset(); setProblem(''); setText(''); setRefusing(next); };
  const submit = () => {
    if (!text.trim()) { setProblem(refusing ? 'Expliquez le refus en quelques mots.' : 'Écrivez la référence donnée par la banque.'); return; }
    if (refusing) save.mutate(() => comptabiliteService.rejeterReversement(payout.publicId, { motif: text.trim() }), () => onDone(`Demande refusée. ${formatCurrency(payout.montant)} retournent au solde de ${payout.paroisseNom}.`));
    else save.mutate(() => comptabiliteService.payerReversement(payout.publicId, { referenceVirement: text.trim() }), () => onDone(`Virement de ${formatCurrency(payout.montant)} enregistré pour ${payout.paroisseNom}.`));
  };
  return (
    <AppDialog
      open
      size="lg"
      title={refusing ? 'Refuser ce virement ?' : `${formatCurrency(payout.montant)} pour ${payout.paroisseNom}`}
      danger={refusing}
      confirmLabel={refusing ? 'Refuser le virement' : 'Le virement est fait'}
      hideConfirm={!editable}
      cancelLabel={editable ? 'Revenir' : 'Fermer'}
      busy={save.isPending}
      onCancel={refusing ? () => switchTo(false) : onClose}
      onConfirm={submit}
    >
      <div className="dialog-form">
        {refusing ? <p>{formatCurrency(payout.montant)} retournent au solde de {payout.paroisseNom}, qui est prévenue par e-mail.</p> : (
          <>
            {editable ? <p>Faites d’abord le virement à la banque, vers ce compte.</p> : null}
            <dl className="facts">
              <div><dt>Titulaire</dt><dd>{payout.titulaireCompte || 'Non renseigné'}</dd></div>
              <div><dt>Banque</dt><dd>{payout.nomBanque || 'Non renseignée'}</dd></div>
              <div><dt>RIB</dt><dd>{payout.ibanOrRib ? <>{payout.ibanOrRib.replace(/(.{4})(?=.)/g, '$1 ')}{editable ? <div><Copy value={payout.ibanOrRib} /></div> : null}</> : 'Non renseigné'}</dd></div>
              <div><dt>Demandé</dt><dd>{formatJour(payout.createdAt)}{payout.demandeParNom ? ` par ${payout.demandeParNom}` : ''}</dd></div>
              {payout.motif ? <div><dt>{payout.statut === 'REJETE' ? 'Motif du refus' : 'Message'}</dt><dd>{payout.motif}</dd></div> : null}
              {payout.traiteAt ? <div><dt>{STATES[payout.statut]}</dt><dd>{formatJour(payout.traiteAt)}</dd></div> : null}
              {payout.referenceVirement ? <div><dt>Référence</dt><dd>{payout.referenceVirement}</dd></div> : null}
            </dl>
          </>
        )}
        {editable ? (
          <div className="form-field">
            <label htmlFor="payout-text">{refusing ? 'Pourquoi ?' : 'Référence du virement'}</label>
            <AppInput id="payout-text" key={refusing ? 'refus' : 'virement'} maxLength={refusing ? 200 : 120} autoComplete="off" aria-describedby="payout-hint" value={text} onChange={(event) => { setProblem(''); setText(event.target.value); }} />
            <small id="payout-hint">{refusing ? 'Par exemple : le RIB est faux.' : 'Elle figure sur le reçu de la banque.'}</small>
          </div>
        ) : null}
        {payout.statut === 'EN_ATTENTE' && !canExecute ? <p className="muted">Le comptable de la plateforme fait les virements.</p> : null}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
        {editable && !refusing ? <button type="button" className="text-action danger" onClick={() => switchTo(true)}>Refuser ce virement</button> : null}
      </div>
    </AppDialog>
  );
}

export default function ReversementsPage() {
  const { has } = usePermissions();
  const { data, isLoading, error, refetch } = usePayouts();
  const [view, setView] = useState('EN_ATTENTE');
  const [open, setOpen] = useState(null);
  const [info, setInfo] = useState('');
  const of = (state) => (data || []).filter((payout) => payout.statut === state);
  const total = (state) => of(state).reduce((sum, payout) => sum + (payout.montant || 0), 0);
  const rows = of(view);

  return (
    <div className="stack">
      <PageHeader title="Virements" subtitle="L’argent des demandes en ligne, à envoyer aux paroisses" />
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les virements.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data ? (
        <>
          <div className="sums">
            <div className="sum"><p>À envoyer</p><strong>{formatCurrency(total('EN_ATTENTE'))}</strong></div>
            <div className="sum"><p>Déjà envoyé</p><strong>{formatCurrency(total('PAYE'))}</strong></div>
          </div>
          <ViewTabs label="Virements affichés" options={VIEWS.map((item) => ({ ...item, count: item.value === 'EN_ATTENTE' ? of(item.value).length : 0 }))} value={view} onChange={(value) => { setInfo(''); setView(value); }} />
          {rows.length ? (
            <ul className="rows">
              {rows.map((payout) => (
                <li key={payout.publicId}>
                  <button type="button" className="row-link row-link--wide" onClick={() => { setInfo(''); setOpen(payout); }}>
                    <span><strong>{payout.paroisseNom}</strong><small>{payout.ibanOrRib ? [payout.titulaireCompte, payout.nomBanque].filter(Boolean).join(', ') : 'RIB manquant'}</small></span>
                    <span className="row-side row-when">{formatJour(payout.traiteAt || payout.createdAt)}</span>
                    <span className="row-side row-amount">{formatCurrency(payout.montant)}</span>
                    <Chevron />
                  </button>
                </li>
              ))}
            </ul>
          ) : <p className="muted" role="status">{VIEWS.find((item) => item.value === view).empty}</p>}
        </>
      ) : null}
      {open ? <PayoutDialog key={open.publicId} payout={open} canExecute={has(PERMISSIONS.PAYOUT_MANAGE)} onClose={() => setOpen(null)} onDone={(text) => { setOpen(null); setInfo(text); }} /> : null}
    </div>
  );
}
