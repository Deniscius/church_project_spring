import React, { useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import PageHeader from '../../../components/ui/PageHeader';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import ReceiptPreviewButton from '../../../components/ui/ReceiptPreviewButton';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { paymentModeLabel } from '../../../constants/paymentModes';
import { useInvalidateParishDemandes } from '../../../hooks/queries/useParishDemandes';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { caisseService } from '../../../services/caisse.service';
import { paymentService } from '../../../services/payment.service';
import { requestService } from '../../../services/request.service';
import { celebrationsOf, demandeCelebration } from '../../../utils/celebrationText';
import { demandeState } from '../../../utils/demandeState';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatDate, formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { formatFideleName } from '../../../utils/personName';
import { validateIntention } from '../../../utils/publicDemandeValidation';
import './RequestDetailsPage.css';

const messageOf = (error, fallback) => (error instanceof Error && error.message) || fallback;

/** Ce qu’il faut faire maintenant, et rien d’autre. */
function NextStep({ demande, canValidate, canCash, busy, onAccept, onRefuse, onCash }) {
  const amount = formatCurrency(demande.montant);
  const state = demandeState(demande);
  const panel = (label, value, children) => (
    <aside className="request-panel" aria-label="Prochaine étape">
      <p>{label}</p>
      <strong>{value}</strong>
      {children}
    </aside>
  );

  if (demande.statusDel || ['ANNULEE', 'REJETEE'].includes(demande.statutDemande)) {
    return panel('Cette demande est', state.label.toLowerCase(), demande.validateBy && demande.statutDemande === 'REJETEE'
      ? <small>Réponse donnée par {demande.validateBy}</small> : null);
  }
  if (demande.statutDemande === 'EN_ATTENTE' && demande.validationRequise) {
    return panel('Messe spéciale', amount, canValidate ? (
      <>
        <AppButton onClick={onAccept} loading={busy}>Accepter la demande</AppButton>
        <AppButton variant="secondary" onClick={onRefuse} disabled={busy}>Refuser</AppButton>
        <small>{demande.emailFidele ? 'La réponse est envoyée au fidèle par e-mail. ' : ''}Il paie une fois la demande acceptée.</small>
      </>
    ) : <small>Le curé ou un vicaire doit accepter ou refuser cette demande.</small>);
  }
  if (demande.statutPaiement === 'PAYE') {
    return panel('Payé', amount, (
      <>
        {demande.codeSuivie ? <ReceiptPreviewButton codeSuivie={demande.codeSuivie} variant="primary" label="Imprimer le reçu" /> : null}
        <small>
          {[paymentModeLabel(demande.modePaiement, demande.typePaiementLibelle),
            demande.dateDetailsPaiement ? `le ${formatDate(demande.dateDetailsPaiement)}` : ''].filter(Boolean).join(', ')}
        </small>
      </>
    ));
  }
  const blocked = demande.paiementDisponible === false;
  return panel('Reste à payer', amount, (
    <>
      {demande.statutPaiement === 'EN_ATTENTE' ? <small>Un paiement en ligne est en cours. Attendez son résultat avant de prendre des espèces.</small> : null}
      {demande.statutPaiement === 'ECHOUE' ? <small>Le paiement en ligne n’a pas abouti.</small> : null}
      {blocked ? <small>{demande.paiementIndisponibleMotif || 'Cette demande ne peut plus être payée.'}</small> : null}
      {canCash && !blocked ? (
        <>
          <AppButton onClick={onCash} loading={busy}>Encaisser {amount}</AppButton>
          <small>En espèces, à votre nom. Le reçu s’imprime ensuite.</small>
        </>
      ) : null}
    </>
  ));
}

function Masses({ demande }) {
  const slots = celebrationsOf(demande);
  if (slots.length < 2) return demandeCelebration(demande) || 'À fixer';
  const done = slots.filter((slot) => slot.celebre).length;
  return (
    <details className="request-masses">
      <summary>{demandeCelebration(demande)}{done ? `, dont ${done} déjà célébrée${done > 1 ? 's' : ''}` : ''}</summary>
      <ul>
        {slots.map((slot) => (
          <li key={slot.date}>
            {majuscule(formatJour(slot.date))}{slot.heure ? `, ${formatHeure(slot.heure)}` : ''}{slot.celebre ? ' (célébrée)' : ''}
          </li>
        ))}
      </ul>
    </details>
  );
}

const ActionLabel = ({ children }) => <><span><strong>{children}</strong></span><Chevron /></>;

export default function RequestDetailsPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const { state: arrival } = useLocation();
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const queryClient = useQueryClient();
  const invalidate = useInvalidateParishDemandes();
  const [info, setInfo] = useState(arrival?.info || null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [dialog, setDialog] = useState(null);
  const [intention, setIntention] = useState('');
  const [intentionError, setIntentionError] = useState('');
  const [reason, setReason] = useState('');
  const [reasonError, setReasonError] = useState('');

  const parishId = activeParish?.id;
  const queryKey = ['demandes', 'paroisse', parishId, 'une', id];
  const query = useQuery({
    queryKey,
    queryFn: ({ signal }) => requestService.getById(id, { signal }),
    enabled: Boolean(id),
  });
  const demande = query.data;

  /** Une action à la fois ; l’écran garde la dernière version connue en cas d’échec. */
  const run = async (action, success, fallback) => {
    setBusy(true);
    setError(null);
    setInfo(null);
    try {
      const updated = await action();
      if (updated) queryClient.setQueryData(queryKey, updated);
      invalidate(parishId);
      setInfo(success);
      setDialog(null);
      return true;
    } catch (failure) {
      const message = messageOf(failure, fallback);
      // Un texte saisi ne se perd pas : la fenêtre reste ouverte avec l’erreur.
      if (dialog === 'intention') setIntentionError(message);
      else if (dialog === 'uncash') setReasonError(message);
      else {
        setError(message);
        setDialog(null);
      }
      return false;
    } finally {
      setBusy(false);
    }
  };

  const answer = (statut) => run(
    () => requestService.updateValidation(id, statut),
    statut === 'VALIDEE' ? 'Demande acceptée. Elle peut maintenant être payée.' : 'Demande refusée.',
    'La réponse n’a pas pu être enregistrée.'
  );
  const collect = () => run(
    async () => { await paymentService.encaisserCaisse(id); return requestService.getById(id); },
    'Paiement en espèces enregistré à votre nom. Vous pouvez imprimer le reçu.',
    'L’encaissement n’a pas pu être enregistré.'
  );
  const uncash = () => {
    if (!reason.trim()) { setReasonError('Écrivez la raison de l’annulation.'); return; }
    run(
      async () => { await caisseService.annulerEncaissement(id, reason.trim()); return requestService.getById(id); },
      'Encaissement annulé. La demande est de nouveau à payer.',
      'L’encaissement n’a pas pu être annulé.'
    );
  };
  const cancel = async () => {
    const done = await run(() => requestService.remove(id), null, 'La demande n’a pas pu être annulée.');
    if (done) navigate(ROUTES.REQUESTS, { replace: true, state: { info: 'Demande annulée. Une trace reste dans les archives.' } });
  };
  const saveIntention = () => {
    const text = intention.trim();
    const check = validateIntention({ intention: text });
    setIntentionError(check.ok ? '' : check.errors[0]);
    if (!check.ok) return;
    run(() => requestService.updateIntention(id, text), 'Intention corrigée.', 'L’intention n’a pas pu être corrigée.');
  };

  if (query.isLoading) return <p className="muted">Chargement…</p>;
  if (!demande) {
    return (
      <div className="stack">
        <PageHeader title="Demande de messe" />
        <LoadError onRetry={query.refetch}>Impossible d’afficher cette demande.</LoadError>
      </div>
    );
  }

  const open = !demande.statusDel && !['ANNULEE', 'REJETEE', 'TERMINEE'].includes(demande.statutDemande);
  const paid = demande.statutPaiement === 'PAYE';
  const celebrated = celebrationsOf(demande).some((slot) => slot.celebre);
  const amount = formatCurrency(demande.montant);
  const canValidate = has(PERMISSIONS.DEMAND_VALIDATE);
  const facts = [
    ['Messe', <Masses key="messe" demande={demande} />],
    ['Demande', [demande.typeDemandeLibelle, demande.forfaitTarifNom].filter(Boolean).join(', ')],
    ['Téléphone', demande.telFidele ? <a href={`tel:${demande.telFidele}`}>{demande.telFidele}</a> : ''],
    ['E-mail', demande.emailFidele ? <a href={`mailto:${demande.emailFidele}`}>{demande.emailFidele}</a> : ''],
    ['Code de suivi', demande.codeSuivie],
    ['Déposée', majuscule(formatJour(demande.createdAt))],
    ...(paid && demande.enregistreParNom && demande.enregistreParNom === demande.encaisseurNom
      ? [['Enregistrée et encaissée par', demande.encaisseurNom]]
      : [['Enregistrée par', demande.enregistreParNom], ['Encaissée par', paid ? demande.encaisseurNom : '']]),
    ['Réponse', demande.validationRequise && demande.validateBy ? `${demande.statutValidation === 'REJETEE' ? 'Refusée' : 'Acceptée'} par ${demande.validateBy}` : ''],
    ['Transaction', demande.idTransaction],
  ].filter(([, value]) => value);

  return (
    <div className="stack">
      <PageHeader title={formatFideleName(demande.prenomFidele, demande.nomFidele)} backTo={arrival?.from} />
      {error ? <p className="alert-error" role="alert">{error}</p> : null}
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {demande.statusDel ? (
        <p className="alert-info">
          Demande archivée{demande.deletedAt ? ` le ${formatDate(demande.deletedAt)}` : ''}{demande.deletedByNom ? ` par ${demande.deletedByNom}` : ''}. Elle reste consultable pour garder une trace.
        </p>
      ) : null}

      <div className="request">
        <div className="request-intention">
          <p>{demande.intention || 'Aucune intention'}</p>
          {has(PERMISSIONS.DEMAND_EDIT) && !demande.statusDel ? (
            <button type="button" className="text-action" onClick={() => { setIntention(demande.intention || ''); setIntentionError(''); setDialog('intention'); }}>
              Corriger l’intention
            </button>
          ) : null}
        </div>

        <NextStep
          demande={demande}
          canValidate={canValidate}
          canCash={has(PERMISSIONS.PAYMENT_MANAGE)}
          busy={busy}
          onAccept={() => answer('VALIDEE')}
          onRefuse={() => setDialog('refuse')}
          onCash={() => setDialog('cash')}
        />

        <div className="request-more">
          <dl className="facts">
            {facts.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}
          </dl>

          <h2>Autres actions</h2>
          <ul className="rows">
            {open && demande.statutPaiement !== 'EN_ATTENTE' && !paid && !celebrated && has(PERMISSIONS.DEMAND_EDIT) ? (
              <li><Link className="row-link" to={`${ROUTES.REQUESTS}/${id}/modifier`}><ActionLabel>Changer le jour ou l’heure</ActionLabel></Link></li>
            ) : null}
            {demande.codeSuivie && !paid ? (
              <li><ReceiptPreviewButton codeSuivie={demande.codeSuivie} asLinkClassName="row-link" label={<ActionLabel>Imprimer le récapitulatif</ActionLabel>} /></li>
            ) : null}
            {demande.facturePublicId && has(PERMISSIONS.INVOICE_READ) ? (
              <li><Link className="row-link" to={`${ROUTES.INVOICES}/${demande.facturePublicId}`}><ActionLabel>Voir la facture {demande.refFacture}</ActionLabel></Link></li>
            ) : null}
            {canValidate && demande.validationRequise && demande.statutDemande === 'REJETEE' && !demande.statusDel ? (
              <li><button type="button" className="row-link" disabled={busy} onClick={() => answer('VALIDEE')}><ActionLabel>Accepter finalement la demande</ActionLabel></button></li>
            ) : null}
            {canValidate && demande.validationRequise && demande.statutDemande === 'VALIDEE' && !paid && !demande.statusDel ? (
              <li><button type="button" className="row-link" onClick={() => setDialog('refuse')}><ActionLabel>Refuser la demande</ActionLabel></button></li>
            ) : null}
            {has(PERMISSIONS.PAYMENT_DELETE) && paid && demande.modePaiement === 'ESPECES' && open && !celebrated ? (
              <li><button type="button" className="row-link" onClick={() => { setReason(''); setReasonError(''); setDialog('uncash'); }}><ActionLabel>Annuler l’encaissement</ActionLabel></button></li>
            ) : null}
            {has(PERMISSIONS.DEMAND_DELETE) && !demande.statusDel && !paid && !celebrated ? (
              <li><button type="button" className="row-link" onClick={() => setDialog('cancel')}><ActionLabel>Annuler la demande</ActionLabel></button></li>
            ) : null}
          </ul>
        </div>
      </div>

      <AppDialog
        open={dialog === 'intention'}
        title="Corriger l’intention"
        confirmLabel="Enregistrer"
        cancelLabel="Revenir"
        busy={busy}
        size="lg"
        promptLabel="Texte lu pendant la messe"
        promptValue={intention}
        onPromptChange={setIntention}
        promptRows={4}
        onCancel={() => setDialog(null)}
        onConfirm={saveIntention}
      >
        {intentionError ? <p className="alert-error" role="alert">{intentionError}</p> : null}
      </AppDialog>
      <AppDialog
        open={dialog === 'cash'}
        title={`Encaisser ${amount} en espèces ?`}
        confirmLabel="Oui, encaisser"
        cancelLabel="Revenir"
        busy={busy}
        onCancel={() => setDialog(null)}
        onConfirm={collect}
      >
        <p>Votre nom, la date et l’heure sont enregistrés. Les espèces restent dans la caisse de la paroisse.</p>
      </AppDialog>
      <AppDialog
        open={dialog === 'uncash'}
        title={`Annuler l’encaissement de ${amount} ?`}
        confirmLabel="Oui, annuler l’encaissement"
        cancelLabel="Revenir"
        danger
        busy={busy}
        promptLabel="Pourquoi ?"
        promptValue={reason}
        promptRows={2}
        onPromptChange={(text) => { setReasonError(''); setReason(text.slice(0, 250)); }}
        onCancel={() => setDialog(null)}
        onConfirm={uncash}
      >
        <p>L’argent sort de la caisse{demande.encaisseurNom ? ` de ${demande.encaisseurNom}` : ''} et la demande redevient à payer. Le reçu déjà remis n’est plus valable. Une trace reste, avec votre nom et la raison.</p>
        {reasonError ? <p className="alert-error" role="alert">{reasonError}</p> : null}
      </AppDialog>
      <AppDialog
        open={dialog === 'refuse'}
        title="Refuser cette demande ?"
        confirmLabel="Oui, refuser"
        cancelLabel="Revenir"
        danger
        busy={busy}
        onCancel={() => setDialog(null)}
        onConfirm={() => answer('REJETEE')}
      >
        <p>La messe ne sera pas célébrée à cette intention.</p>
      </AppDialog>
      <AppDialog
        open={dialog === 'cancel'}
        title="Annuler cette demande ?"
        confirmLabel="Oui, annuler la demande"
        cancelLabel="Revenir"
        danger
        busy={busy}
        onCancel={() => setDialog(null)}
        onConfirm={cancel}
      >
        <p>Elle quitte les listes et l’intention ne sera pas lue. Une trace reste dans les archives, avec votre nom.</p>
      </AppDialog>
    </div>
  );
}
