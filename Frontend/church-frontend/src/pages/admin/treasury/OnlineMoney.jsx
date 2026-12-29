import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import LoadError from '../../../components/ui/LoadError';
import { PERMISSIONS } from '../../../constants/roles';
import { ROUTES } from '../../../constants/routes';
import { usePermissions } from '../../../hooks/usePermissions';
import { comptabiliteService } from '../../../services/inscription.service';
import { parishService } from '../../../services/parish.service';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';
import BankDialog from './BankDialog';

const MINIMUM = 100;
const TRANSFER_STATES = {
  EN_ATTENTE: { label: 'Virement demandé', due: true },
  PAYE: { label: 'Virement fait' },
  REJETE: { label: 'Refusé' },
};

function TransferDialog({ available, busy, error, onClose, onSubmit }) {
  const [amount, setAmount] = useState(String(available));
  const [reason, setReason] = useState('');
  const [problem, setProblem] = useState('');
  const submit = () => {
    const value = Number(amount);
    if (!value || value < MINIMUM) { setProblem(`Demandez au moins ${formatCurrency(MINIMUM)}.`); return; }
    if (value > available) { setProblem(`Vous pouvez demander ${formatCurrency(available)} au plus.`); return; }
    setProblem('');
    onSubmit({ montant: value, motif: reason.trim() });
  };
  return (
    <AppDialog open title="Demander le virement" confirmLabel="Demander le virement" cancelLabel="Revenir" busy={busy} onCancel={onClose} onConfirm={submit}>
      <div className="dialog-form">
        <div className="form-field">
          <label htmlFor="transfer-amount">Montant en F CFA</label>
          <AppInput id="transfer-amount" inputMode="numeric" autoComplete="off" aria-describedby="transfer-hint" value={amount} onChange={(event) => setAmount(event.target.value.replace(/\D/g, ''))} />
          <small id="transfer-hint">Tout ce qui est disponible : {formatCurrency(available)}</small>
        </div>
        <div className="form-field">
          <label htmlFor="transfer-reason">Motif <span className="optional">(facultatif)</span></label>
          <AppInput id="transfer-reason" maxLength={200} value={reason} onChange={(event) => setReason(event.target.value)} />
        </div>
        {problem || error ? <p className="alert-error" role="alert">{problem || error}</p> : null}
      </div>
    </AppDialog>
  );
}

/** Argent payé en ligne : ce qui attend, le compte à créditer, les virements. */
export default function OnlineMoney({ parishId }) {
  const { has } = usePermissions();
  const queryClient = useQueryClient();
  const [dialog, setDialog] = useState(null);
  const [info, setInfo] = useState('');
  const canRequest = has(PERMISSIONS.TREASURY_MANAGE);
  const canEditBank = has(PERMISSIONS.PARISH_SETTINGS_MANAGE);

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['tresorerie', parishId],
    queryFn: async () => {
      const [account, transfers, parish] = await Promise.all([
        comptabiliteService.getCompte(parishId),
        comptabiliteService.listReversementsParoisse(parishId),
        parishService.getById(parishId),
      ]);
      return { account, transfers: transfers || [], parish };
    },
  });
  const act = useMutation({
    mutationFn: ({ action }) => action(),
    onSuccess: async (_, { done }) => {
      await queryClient.invalidateQueries({ queryKey: ['tresorerie', parishId] });
      setDialog(null);
      setInfo(done);
    },
  });
  const open = (name) => { act.reset(); setInfo(''); setDialog(name); };

  if (error) return <LoadError onRetry={refetch}>Impossible d’afficher l’argent reçu en ligne.</LoadError>;
  if (isLoading) return <p className="muted">Chargement…</p>;

  const { account, transfers, parish } = data;
  const available = account?.soldeDisponible ?? 0;
  const requested = account?.soldeEnAttente ?? 0;
  const failure = act.error ? (act.error.message || 'L’enregistrement n’a pas abouti.') : '';

  return (
    <>
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      <section>
        <div className="sum">
          <p>Disponible pour la paroisse</p>
          <strong>{formatCurrency(available)}</strong>
          {requested ? <p className="muted">{formatCurrency(requested)} déjà demandés, virement à venir.</p> : null}
        </div>
        {canRequest && available >= MINIMUM && parish?.ibanOrRib ? (
          <div className="button-row"><AppButton onClick={() => open('transfer')}>Demander le virement</AppButton></div>
        ) : null}
        {!canRequest && available >= MINIMUM ? (
          <p className="muted">
            Le comptable de la paroisse demande les virements.
            {has(PERMISSIONS.USER_MANAGE) ? <> Pas encore de comptable ? <Link to={ROUTES.TEAM}>Ajoutez-le à l’équipe</Link>.</> : null}
          </p>
        ) : null}
      </section>

      <section>
        <div className="section-head">
          <h2>Compte à créditer</h2>
          {canEditBank && parish?.ibanOrRib ? <button type="button" className="text-action" onClick={() => open('bank')}>Modifier</button> : null}
        </div>
        {parish?.ibanOrRib ? (
          <dl className="facts">
            <div><dt>Titulaire</dt><dd>{parish.titulaireCompte || 'Non renseigné'}</dd></div>
            <div><dt>Banque</dt><dd>{parish.nomBanque || 'Non renseignée'}</dd></div>
            <div><dt>Numéro</dt><dd>{parish.ibanOrRib}</dd></div>
          </dl>
        ) : (
          <>
            <p>{canEditBank ? 'Indiquez le compte bancaire de la paroisse pour recevoir les virements.' : 'Aucun compte bancaire. L’administrateur de la paroisse doit l’indiquer avant tout virement.'}</p>
            {canEditBank ? <AppButton onClick={() => open('bank')}>Indiquer le compte bancaire</AppButton> : null}
          </>
        )}
      </section>

      <section>
        <h2>Virements</h2>
        {transfers.length ? (
          <ul className="rows">
            {[...transfers].sort((a, b) => String(b.createdAt).localeCompare(String(a.createdAt))).map((transfer) => {
              const state = TRANSFER_STATES[transfer.statut] || { label: transfer.statut };
              return (
                <li key={transfer.publicId} className="row-item">
                  <div>
                    <p>{formatCurrency(transfer.montant)}</p>
                    <small>
                      Demandé le {formatJour(transfer.createdAt)}{transfer.demandeParNom ? ` par ${transfer.demandeParNom}` : ''}
                      {transfer.referenceVirement ? `, référence ${transfer.referenceVirement}` : ''}
                    </small>
                    {transfer.motif ? <small>{majuscule(transfer.motif)}</small> : null}
                  </div>
                  <span className={state.due ? 'due' : ''}>{state.label}</span>
                </li>
              );
            })}
          </ul>
        ) : <p className="muted">Aucun virement demandé.</p>}
      </section>

      {dialog === 'transfer' ? (
        <TransferDialog
          available={available}
          busy={act.isPending}
          error={failure}
          onClose={() => setDialog(null)}
          onSubmit={(values) => act.mutate({
            action: () => comptabiliteService.demanderReversement({ paroissePublicId: parishId, ...values }),
            done: `Virement de ${formatCurrency(values.montant)} demandé. Vous serez prévenu par e-mail.`,
          })}
        />
      ) : null}
      {dialog === 'bank' ? (
        <BankDialog
          parish={parish}
          busy={act.isPending}
          error={failure}
          onClose={() => setDialog(null)}
          onSubmit={(values) => act.mutate({ action: () => parishService.updateCoordonnees(parishId, values), done: 'Compte bancaire enregistré.' })}
        />
      ) : null}
    </>
  );
}
