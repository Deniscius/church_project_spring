import React, { useState } from 'react';
import { PERMISSIONS } from '../../constants/roles';
import { usePlatformSave, useSubscriptionOffers } from '../../hooks/queries/usePlatform';
import { usePermissions } from '../../hooks/usePermissions';
import { comptabiliteService } from '../../services/inscription.service';
import { copyText } from '../../utils/clipboard';
import { formatCurrency } from '../../utils/formatCurrency';
import { formatDate } from '../../utils/formatDate';
import { days, lastActivation, offerLine, planName, subscriptionState } from '../../utils/subscriptions';
import AppButton from '../ui/AppButton';
import AppDialog from '../ui/AppDialog';
import AppInput from '../ui/AppInput';
import ChoiceList from '../ui/ChoiceList';

const GIFTS = [7, 15, 30, 90].map((count) => ({ value: count, label: days(count) }));

function PlanDialog({ title, confirmLabel, intro, offers, usual, save, onClose, onConfirm }) {
  const [chosen, setChosen] = useState('');
  const known = (code) => offers.some((offer) => offer.code === code);
  const plan = known(chosen) ? chosen : known(usual) ? usual : offers[0]?.code || '';
  return (
    <AppDialog open title={title} confirmLabel={confirmLabel} cancelLabel="Revenir" busy={save.isPending} onCancel={onClose} onConfirm={() => plan && onConfirm(plan)}>
      <div className="dialog-form">
        <p>{intro}</p>
        <ChoiceList legend="Formule" options={offers.map((offer) => ({ value: offer.code, label: offer.nom, hint: offerLine(offer) }))} value={plan} onChange={setChosen} />
        {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}

function PaymentLink({ url, parishName, onClose }) {
  const [copied, setCopied] = useState('');
  return (
    <AppDialog
      open
      title="Le lien de paiement est prêt"
      confirmLabel="Copier le lien"
      cancelLabel="Fermer"
      onCancel={onClose}
      onConfirm={async () => setCopied((await copyText(url)) ? 'Lien copié.' : 'La copie n’a pas marché : sélectionnez le lien et copiez-le.')}
    >
      <div className="dialog-form">
        <p>Envoyez-le à {parishName}. Il reste ouvert environ une heure, et l’abonnement démarre dès que le paiement est reçu.</p>
        <div className="form-field">
          <label htmlFor="subscription-link">Lien de paiement</label>
          <AppInput id="subscription-link" readOnly value={url} onFocus={(event) => event.target.select()} />
        </div>
        <p role="status">{copied}</p>
        <a className="text-action" href={url} target="_blank" rel="noreferrer">Ouvrir la page de paiement</a>
      </div>
    </AppDialog>
  );
}

/**
 * L’abonnement d’une paroisse et ce que ce compte a le droit d’y faire.
 * parish : { id, name, active } ; usualPlan : formule demandée à l’inscription.
 */
export default function SubscriptionCard({ parish, subscription, usualPlan }) {
  const { has } = usePermissions();
  const canCheckout = has(PERMISSIONS.SUBSCRIPTION_CHECKOUT);
  const canActivate = has(PERMISSIONS.SUBSCRIPTION_ACTIVATE);
  const canManage = has(PERMISSIONS.SUBSCRIPTION_MANAGE);
  const { data: offers = [] } = useSubscriptionOffers();
  const save = usePlatformSave();
  const [dialog, setDialog] = useState('');
  const [link, setLink] = useState('');
  const [gift, setGift] = useState(30);
  const [info, setInfo] = useState('');
  const [noLink, setNoLink] = useState(false);

  const open = (next) => { save.reset(); setInfo(''); setNoLink(false); setDialog(next); };
  const run = (action, done) => save.mutate(action, (result) => {
    setDialog('');
    setLink(result?.paymentUrl || '');
    if (done) setInfo(done);
    else setNoLink(!result?.paymentUrl);
  });
  const state = subscriptionState(subscription);
  const usual = subscription?.plan || usualPlan;
  const started = ['ACTIF', 'EXPIRE'].includes(subscription?.statut) || subscription?.enTolerance;
  const waiting = subscription?.statut === 'EN_ATTENTE';
  const activated = lastActivation(subscription);

  return (
    <section className="card" aria-labelledby="subscription-title">
      <div className="section-head">
        <h2 id="subscription-title">Abonnement</h2>
        <strong className={state.due ? 'due' : undefined}>{state.label}</strong>
      </div>
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {noLink ? <p className="alert-error" role="alert">Le paiement en ligne n’est pas disponible : aucun lien n’a pu être préparé. Si la paroisse paie autrement, choisissez « Paiement déjà reçu ».</p> : null}
      {subscription ? (
        <dl className="facts">
          <div><dt>Formule</dt><dd>{planName(subscription.plan, offers)}, {formatCurrency(subscription.montant)}</dd></div>
          {subscription.finAt ? <div><dt>{started && subscription.joursRestants < 0 ? 'Fini le' : 'Jusqu’au'}</dt><dd>{formatDate(subscription.finAt)}</dd></div> : null}
          {activated ? <div><dt>Ouvert le</dt><dd>{activated}</dd></div> : null}
        </dl>
      ) : null}
      {subscription?.enTolerance ? <p>La paroisse garde encore son accès pendant quelques jours.</p> : null}
      {parish.active ? null : <p>{subscription && !waiting ? 'La paroisse ne peut plus se connecter. Son accès revient avec un nouvel abonnement.' : 'La paroisse ne peut pas encore se connecter. Son accès s’ouvre avec l’abonnement.'}</p>}
      {canCheckout || canActivate ? (
        <div className="button-row">
          {canCheckout ? <AppButton variant={parish.active ? 'secondary' : 'primary'} disabled={!offers.length} onClick={() => open('checkout')}>Demander le paiement</AppButton> : null}
          {canActivate ? <AppButton variant={parish.active || canCheckout ? 'secondary' : 'primary'} disabled={!offers.length} onClick={() => open('activate')}>Paiement déjà reçu</AppButton> : null}
        </div>
      ) : <p className="muted">Votre compte peut seulement consulter l’abonnement.</p>}
      {canManage && (started || waiting) ? (
        <div className="button-row">
          {started ? <button type="button" className="text-action" onClick={() => open('gift')}>Offrir des jours</button> : null}
          {waiting ? <button type="button" className="text-action" onClick={() => open('cancel')}>Annuler le paiement attendu</button> : null}
          {started ? <button type="button" className="text-action danger" onClick={() => open('end')}>Mettre fin à l’abonnement</button> : null}
        </div>
      ) : null}

      {dialog === 'checkout' ? (
        <PlanDialog title={`Demander le paiement à ${parish.name}`} confirmLabel="Préparer le lien" intro="Vous obtenez un lien de paiement à envoyer à la paroisse. Les frais du paiement s’ajoutent au prix de la formule." offers={offers} usual={usual} save={save} onClose={() => setDialog('')} onConfirm={(plan) => run(() => comptabiliteService.checkoutAbonnement(parish.id, plan))} />
      ) : null}
      {dialog === 'activate' ? (
        <PlanDialog title={`Paiement reçu de ${parish.name}`} confirmLabel={parish.active ? 'Renouveler l’abonnement' : 'Ouvrir l’accès'} intro="Seulement si l’argent est déjà arrivé : en espèces, par virement ou par un autre moyen. L’abonnement démarre aussitôt." offers={offers} usual={usual} save={save} onClose={() => setDialog('')} onConfirm={(plan) => run(() => comptabiliteService.activerAbonnement(parish.id, plan), 'Abonnement ouvert.')} />
      ) : null}
      {dialog === 'gift' ? (
        <AppDialog open title={`Offrir des jours à ${parish.name}`} confirmLabel={`Offrir ${days(gift)}`} cancelLabel="Revenir" busy={save.isPending} onCancel={() => setDialog('')} onConfirm={() => run(() => comptabiliteService.prolongerAbonnement(parish.id, gift), 'Jours ajoutés.')}>
          <div className="dialog-form">
            <p>Les jours s’ajoutent à l’abonnement, sans nouveau paiement.</p>
            <ChoiceList legend="Combien de jours ?" options={GIFTS} value={gift} onChange={setGift} />
            {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
          </div>
        </AppDialog>
      ) : null}
      {dialog === 'cancel' ? (
        <AppDialog open title="Ne plus attendre ce paiement ?" confirmLabel="Oui, annuler" cancelLabel="Revenir" busy={save.isPending} onCancel={() => setDialog('')} onConfirm={() => run(() => comptabiliteService.annulerAbonnementPending(subscription.publicId), 'Paiement annulé.')}>
          <p>Le lien envoyé à {parish.name} ne servira plus. Vous pourrez en préparer un autre.</p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
      {dialog === 'end' ? (
        <AppDialog open danger title={`Mettre fin à l’abonnement de ${parish.name} ?`} confirmLabel="Oui, y mettre fin" cancelLabel="Revenir" busy={save.isPending} onCancel={() => setDialog('')} onConfirm={() => run(() => comptabiliteService.resilierAbonnement(parish.id), 'Abonnement terminé.')}>
          <p>La paroisse perd tout de suite son accès. Ses demandes et ses comptes sont gardés.</p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
      {link ? <PaymentLink url={link} parishName={parish.name} onClose={() => setLink('')} /> : null}
    </section>
  );
}
