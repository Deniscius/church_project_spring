import React, { useEffect, useState } from 'react';
import AppDialog from '../../../components/ui/AppDialog';
import { copyText } from '../../../utils/clipboard';
import { formatDate } from '../../../utils/formatDate';
import { digitsOnly } from '../../../utils/phone';
import { leaderAddress, reminderText } from '../../../utils/programs';

/** Le message à envoyer au responsable : son lien, sans compte ni mot de passe. */
export default function LinkDialog({ program, year, parish, save, onClose }) {
  const [copied, setCopied] = useState(null);
  const [renewed, setRenewed] = useState(false);
  const { mutate, data: link, error, isPending } = save;
  const path = `/programmes/${program.groupId}/lien?annee=${year.id}`;
  useEffect(() => { mutate([path, 'POST', { renew: false }]); }, [mutate, path]);
  const text = link ? reminderText({ leader: program.leader, group: program.name, parish, year, address: leaderAddress(link.token) }) : '';
  const phone = digitsOnly(program.phone);
  const copy = async () => setCopied(await copyText(text));

  return (
    <AppDialog open size="lg" title={`Écrire à ${program.leader || program.name}`} cancelLabel="Fermer" confirmLabel={copied ? 'Message copié' : 'Copier le message'} busy={isPending} onCancel={onClose} onConfirm={copy}>
      <div className="dialog-form">
        {error ? <p className="alert-error" role="alert">{error.message}</p> : null}
        {link ? <p className="reminder">{text}</p> : <p className="muted">Préparation du message…</p>}
        {copied ? <p role="status">Collez-le dans un SMS, un e-mail ou WhatsApp.</p> : null}
        {copied === false ? <p className="alert-error" role="alert">La copie n’a pas marché. Sélectionnez le message, puis copiez-le.</p> : null}
        {link && phone.length >= 10 ? <a className="btn btn-secondary" href={`https://wa.me/${phone}?text=${encodeURIComponent(text)}`} target="_blank" rel="noreferrer">Envoyer par WhatsApp</a> : null}
        {link ? (
          <details className="more">
            <summary>Le lien a été vu par quelqu’un d’autre ?</summary>
            <p>Il fonctionne jusqu’au {formatDate(link.expiresOn)}. Un nouveau lien ferme l’ancien tout de suite ; pensez à renvoyer le message.</p>
            {renewed ? <p role="status"><strong>Nouveau lien prêt, l’ancien est fermé.</strong></p> : (
              <button type="button" className="text-action" onClick={() => mutate([path, 'POST', { renew: true }], { onSuccess: () => { setRenewed(true); setCopied(null); } })}>Faire un nouveau lien</button>
            )}
          </details>
        ) : null}
      </div>
    </AppDialog>
  );
}
