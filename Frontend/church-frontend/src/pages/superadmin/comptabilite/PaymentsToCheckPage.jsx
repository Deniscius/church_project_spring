import React, { useState } from 'react';
import AppDialog from '../../../components/ui/AppDialog';
import AppButton from '../../../components/ui/AppButton';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { usePaymentsToCheck, usePlatformSave } from '../../../hooks/queries/usePlatform';
import { usePermissions } from '../../../hooks/usePermissions';
import { comptabiliteService } from '../../../services/inscription.service';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour } from '../../../utils/formatDate';

const titleOf = (payment) => (payment.subscription ? 'Abonnement' : payment.nom || 'Demande de messe');

function PaymentDialog({ payment, canAct, onClose, onDone }) {
  const [closing, setClosing] = useState(false);
  const [note, setNote] = useState('');
  const save = usePlatformSave();
  const ask = () => save.mutate(() => comptabiliteService.reinterrogerPaiement(payment.id), (left) => {
    if (left.some((item) => item.id === payment.id)) setNote('SasPay donne toujours la même réponse.');
    else onDone('SasPay a répondu : ce paiement est à jour.');
  });
  const close = () => save.mutate(() => comptabiliteService.classerPaiement(payment.id), () => onDone('Affaire classée. La personne peut payer de nouveau.'));
  return (
    <AppDialog
      open
      size="lg"
      title={closing ? 'Classer ce paiement ?' : `${titleOf(payment)}, ${formatCurrency(payment.montantAttendu)}`}
      danger={closing}
      confirmLabel={closing ? 'Oui, classer' : 'Demander à SasPay'}
      hideConfirm={!canAct || (!closing && !payment.referenceSaspay)}
      cancelLabel={closing ? 'Revenir' : 'Fermer'}
      busy={save.isPending}
      onCancel={closing ? () => { save.reset(); setClosing(false); } : onClose}
      onConfirm={closing ? close : ask}
    >
      <div className="dialog-form">
        {closing ? <p>Faites-le seulement si rien n’a été débité, ou si l’argent a été rendu. La paroisse ne recevra rien pour ce paiement.</p> : (
          <>
            <p>{payment.montantRecu == null
              ? 'SasPay n’a pas confirmé ce paiement. Cherchez-le dans votre compte SasPay.'
              : 'Le montant reçu n’est pas celui attendu. Rien n’a été versé à la paroisse.'}</p>
            <dl className="facts">
              <div><dt>Attendu</dt><dd>{formatCurrency(payment.montantAttendu)}</dd></div>
              {payment.montantRecu != null ? <div><dt>Reçu</dt><dd>{formatCurrency(payment.montantRecu)}</dd></div> : null}
              <div><dt>Paroisse</dt><dd>{payment.paroisse || 'Inconnue'}</dd></div>
              {payment.codeSuivie ? <div><dt>Code de suivi</dt><dd>{payment.codeSuivie}</dd></div> : null}
              {payment.telephone ? <div><dt>Téléphone</dt><dd><a className="text-action" href={`tel:${payment.telephone}`}>{payment.telephone}</a></dd></div> : null}
              <div><dt>Date</dt><dd>{formatJour(payment.date)}</dd></div>
              <div><dt>Référence SasPay</dt><dd>{payment.referenceSaspay || 'Aucune'}</dd></div>
            </dl>
          </>
        )}
        {note && !save.isPending ? <p role="status">{note}</p> : null}
        {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        {canAct && !closing ? <AppButton variant="secondary" onClick={() => { save.reset(); setNote(''); setClosing(true); }}>Classer ce paiement</AppButton> : null}
        {!canAct ? <p className="muted">Le comptable de la plateforme règle ces paiements.</p> : null}
      </div>
    </AppDialog>
  );
}

/** Paiements en ligne que Missanye n’a pas pu confirmer seul. */
export default function PaymentsToCheckPage() {
  const { has } = usePermissions();
  const { data, isLoading, error, refetch } = usePaymentsToCheck();
  const [open, setOpen] = useState(null);
  const [info, setInfo] = useState('');
  return (
    <div className="stack">
      <PageHeader title="Paiements à vérifier" subtitle="SasPay n’a pas donné la réponse attendue" />
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher ces paiements.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data?.length ? (
        <ul className="rows">
          {data.map((payment) => (
            <li key={payment.id}>
              <button type="button" className="row-link row-link--wide" onClick={() => { setInfo(''); setOpen(payment); }}>
                <span><strong>{titleOf(payment)}</strong><small>{payment.paroisse}</small></span>
                <span className="row-side row-when">{formatJour(payment.date)}</span>
                <span className="row-side row-amount">{formatCurrency(payment.montantAttendu)}</span>
                <Chevron />
              </button>
            </li>
          ))}
        </ul>
      ) : null}
      {data && !data.length ? <p className="muted" role="status">Aucun paiement à vérifier.</p> : null}
      {open ? <PaymentDialog key={open.id} payment={open} canAct={has(PERMISSIONS.PAYOUT_MANAGE)} onClose={() => setOpen(null)} onDone={(text) => { setOpen(null); setInfo(text); }} /> : null}
    </div>
  );
}
