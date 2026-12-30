import React, { useState } from 'react';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import LoadError from '../../../components/ui/LoadError';
import Pager from '../../../components/ui/Pager';
import { PERMISSIONS } from '../../../constants/roles';
import { useCaisse, useCaisseAction } from '../../../hooks/queries/useCaisse';
import { usePermissions } from '../../../hooks/usePermissions';
import { caisseService } from '../../../services/caisse.service';
import { formatCurrency } from '../../../utils/formatCurrency';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';

const paymentCount = (nombre) => `${nombre} paiement${nombre > 1 ? 's' : ''}`;
const moment = (value) => `${formatJour(value)}, ${formatHeure(String(value).slice(11, 16))}`;
const gapText = (ecart) => `${formatCurrency(Math.abs(ecart))} ${ecart < 0 ? 'en moins' : 'en trop'}`;

/** Ce qu’il faut savoir d’une caisse clôturée, sur deux lignes au plus. */
function ClosingText({ closing }) {
  const other = closing.cloturePar !== closing.secretaire;
  return (
    <div>
      <p>{closing.secretaire}</p>
      <small>
        {paymentCount(closing.nombre)}, clôturée {moment(closing.clotureLe)}{other ? ` par ${closing.cloturePar}` : ''}
      </small>
      {closing.ecart ? <small className="due">{gapText(closing.ecart)} : {closing.motifEcart}</small> : null}
      {closing.statut === 'RECUE' ? <small>Reçue par {closing.traitePar}, {formatJour(closing.traiteLe)}</small> : null}
      {closing.statut === 'RENVOYEE' ? <small>Renvoyée par {closing.traitePar} : {closing.motifRenvoi}</small> : null}
    </div>
  );
}

function CountDialog({ drawer, action, onClose, onDone, parishId }) {
  const [counted, setCounted] = useState('');
  const [reason, setReason] = useState('');
  const [problem, setProblem] = useState('');
  const amount = counted === '' ? null : Number(counted);
  const gap = amount === null ? 0 : amount - drawer.attendu;

  const close = () => {
    if (amount === null) return setProblem('Comptez l’argent, puis écrivez le total.');
    if (gap && !reason.trim()) return setProblem('Expliquez l’écart en quelques mots.');
    setProblem('');
    return action.mutate(
      () => caisseService.cloturer(parishId, { secretaireId: drawer.secretaireId, attendu: drawer.attendu, compte: amount, motif: reason.trim() || null }),
      { onSuccess: () => onDone(`Caisse clôturée : ${formatCurrency(amount)} à remettre au comptable.`) }
    );
  };

  return (
    <AppDialog
      open
      title={drawer.aMoi ? 'Clôturer votre caisse' : `Clôturer la caisse de ${drawer.nom}`}
      confirmLabel="Clôturer la caisse"
      cancelLabel="Revenir"
      busy={action.isPending}
      onCancel={onClose}
      onConfirm={close}
    >
      <p>Il doit y avoir <strong>{formatCurrency(drawer.attendu)}</strong>. Comptez l’argent, puis écrivez ce que vous trouvez.</p>
      <div className="form-field">
        <label htmlFor="drawer-counted">Argent compté, en F CFA</label>
        <input id="drawer-counted" className="input" inputMode="numeric" autoComplete="off" value={counted} onChange={(event) => { setProblem(''); setCounted(event.target.value.replace(/\D/g, '').slice(0, 12)); }} />
      </div>
      {gap ? (
        <div className="form-field">
          <label htmlFor="drawer-reason">Pourquoi {gapText(gap)} ?</label>
          <input id="drawer-reason" className="input" maxLength={250} autoComplete="off" value={reason} onChange={(event) => { setProblem(''); setReason(event.target.value); }} />
        </div>
      ) : null}
      <p className="muted">Si des paiements ont été notés sans connexion dans l’application Windows, envoyez-les d’abord.</p>
      {problem || action.error ? <p className="alert-error" role="alert">{problem || action.error.message}</p> : null}
    </AppDialog>
  );
}

/** Le chemin des espèces : dans la caisse de la secrétaire, puis chez le comptable. */
export default function CashDrawers({ parishId }) {
  const { has } = usePermissions();
  const [page, setPage] = useState(0);
  const [counting, setCounting] = useState(null);
  const [answer, setAnswer] = useState(null);
  const [reason, setReason] = useState('');
  const [reasonProblem, setReasonProblem] = useState('');
  const [info, setInfo] = useState('');
  const { data, isLoading, isPlaceholderData, error, refetch } = useCaisse(parishId, page);
  const action = useCaisseAction(parishId);
  if (error && !data) return <LoadError onRetry={refetch}>Impossible d’afficher les caisses.</LoadError>;
  if (isLoading) return <p className="muted">Chargement…</p>;

  const collects = has(PERMISSIONS.PAYMENT_MANAGE);
  const receives = has(PERMISSIONS.TREASURY_MANAGE);
  const mine = data.ouvertes.find((drawer) => drawer.aMoi);
  const others = data.ouvertes.filter((drawer) => !drawer.aMoi);
  // Le total vient toujours de la dernière lecture, jamais du moment où la fenêtre s’est ouverte.
  const drawer = data.ouvertes.find((item) => item.secretaireId === counting);
  const start = (open) => { action.reset(); setInfo(''); open(); };
  const done = (message) => { setCounting(null); setAnswer(null); setInfo(message); };
  const respond = () => {
    const { closing, kind } = answer;
    if (kind === 'return' && !reason.trim()) return setReasonProblem('Écrivez la raison : la secrétaire la lira.');
    return action.mutate(
      () => (kind === 'receive' ? caisseService.recevoir(parishId, closing.publicId) : caisseService.renvoyer(parishId, closing.publicId, reason.trim())),
      { onSuccess: () => done(kind === 'receive' ? `${formatCurrency(closing.compte)} reçus de ${closing.secretaire}.` : `La caisse est renvoyée à ${closing.secretaire}, qui doit la recompter.`) }
    );
  };
  const failure = reasonProblem || action.error?.message;

  return (
    <>
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {collects ? (
        <section>
          <h2>Votre caisse</h2>
          {mine ? (
            <>
              <div className="sum"><strong>{formatCurrency(mine.attendu)}</strong><p>{paymentCount(mine.nombre)} depuis {formatJour(mine.premier)}</p></div>
              <div className="button-row"><AppButton onClick={() => start(() => setCounting(mine.secretaireId))}>Clôturer ma caisse</AppButton></div>
            </>
          ) : <p className="muted">Elle est vide. Elle se remplit à chaque paiement en espèces que vous encaissez.</p>}
        </section>
      ) : null}
      {data.aRecevoir.length ? (
        <section>
          <h2>{receives ? 'À recevoir' : 'À remettre au comptable'}</h2>
          <ul className="rows">
            {data.aRecevoir.map((closing, index) => (
              <li key={closing.publicId} className="row-item drawer">
                <ClosingText closing={closing} />
                <strong>{formatCurrency(closing.compte)}</strong>
                {receives ? (
                  <div className="drawer-actions">
                    <AppButton variant={index ? 'secondary' : 'primary'} onClick={() => start(() => setAnswer({ closing, kind: 'receive' }))}>J’ai reçu l’argent</AppButton>
                    <button type="button" className="text-action" onClick={() => start(() => { setReason(''); setReasonProblem(''); setAnswer({ closing, kind: 'return' }); })}>Renvoyer</button>
                  </div>
                ) : null}
              </li>
            ))}
          </ul>
        </section>
      ) : null}
      {others.length ? (
        <section>
          <h2>{collects ? 'Autres caisses' : 'Caisses du secrétariat'}</h2>
          <ul className="rows">
            {others.map((item) => (
              <li key={item.secretaireId} className="row-item drawer">
                <div>
                  <p>{item.nom}</p>
                  <small>{paymentCount(item.nombre)} depuis {formatJour(item.premier)}</small>
                  {item.partie ? <small className="due">N’a plus accès au secrétariat</small> : null}
                </div>
                <strong>{formatCurrency(item.attendu)}</strong>
                {collects && item.aCloturer ? (
                  <div className="drawer-actions"><button type="button" className="text-action" onClick={() => start(() => setCounting(item.secretaireId))}>Clôturer cette caisse</button></div>
                ) : null}
              </li>
            ))}
          </ul>
        </section>
      ) : null}
      {!collects && !data.ouvertes.length && !data.aRecevoir.length ? <p className="muted" role="status">Tout l’argent du secrétariat a été remis.</p> : null}
      {data.totalHistorique ? (
        <details className="more">
          <summary>Caisses déjà traitées</summary>
          <ul className="rows" aria-busy={isPlaceholderData}>
            {data.historique.map((closing) => (
              <li key={closing.publicId} className="row-item"><ClosingText closing={closing} /><strong>{formatCurrency(closing.compte)}</strong></li>
            ))}
          </ul>
          <Pager data={{ totalElements: data.totalHistorique, size: data.size }} page={page} busy={isPlaceholderData} onChange={setPage} />
        </details>
      ) : null}

      {drawer ? <CountDialog key={drawer.attendu} drawer={drawer} parishId={parishId} action={action} onClose={() => setCounting(null)} onDone={done} /> : null}
      <AppDialog
        open={answer?.kind === 'receive'}
        title={answer ? `${majuscule(formatCurrency(answer.closing.compte))} reçus de ${answer.closing.secretaire} ?` : ''}
        confirmLabel="Oui, je les ai"
        cancelLabel="Revenir"
        busy={action.isPending}
        onCancel={() => setAnswer(null)}
        onConfirm={respond}
      >
        <p>Comptez l’argent avant de confirmer. Votre nom, la date et l’heure sont enregistrés, et cela ne se change plus.</p>
        {failure ? <p className="alert-error" role="alert">{failure}</p> : null}
      </AppDialog>
      <AppDialog
        open={answer?.kind === 'return'}
        title={answer ? `Renvoyer la caisse de ${answer.closing.secretaire} ?` : ''}
        confirmLabel="Renvoyer la caisse"
        cancelLabel="Revenir"
        busy={action.isPending}
        promptLabel="Qu’est-ce qui ne va pas ?"
        promptValue={reason}
        promptRows={2}
        onPromptChange={(text) => { setReasonProblem(''); setReason(text.slice(0, 250)); }}
        onCancel={() => setAnswer(null)}
        onConfirm={respond}
      >
        <p>Rendez-lui aussi l’argent. Elle devra recompter et clôturer à nouveau.</p>
        {failure ? <p className="alert-error" role="alert">{failure}</p> : null}
      </AppDialog>
    </>
  );
}
