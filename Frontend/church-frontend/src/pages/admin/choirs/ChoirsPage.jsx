import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import { choirService } from '../../../services/choir.service';
import { copyText } from '../../../utils/clipboard';
import { formatDate, formatJour } from '../../../utils/formatDate';

function ChoirDialog({ choir, save, onClose, onSubmit, onInvite, onRemove }) {
  const [name, setName] = useState(choir?.nom || '');
  const [description, setDescription] = useState(choir?.description || '');
  const [problem, setProblem] = useState('');
  const submit = () => {
    if (name.trim().length < 2) { setProblem('Écrivez le nom de la chorale.'); return; }
    setProblem('');
    onSubmit({ nom: name.trim(), description: description.trim() || null });
  };
  return (
    <AppDialog open title={choir ? 'Modifier la chorale' : 'Ajouter une chorale'} confirmLabel={choir ? 'Enregistrer' : 'Ajouter'} cancelLabel="Revenir" busy={save.isPending} onCancel={onClose} onConfirm={submit}>
      <div className="dialog-form">
        <div className="form-field"><label htmlFor="choir-name">Nom</label><AppInput id="choir-name" maxLength={150} value={name} onChange={(event) => setName(event.target.value)} /></div>
        <div className="form-field"><label htmlFor="choir-text">Description <span className="optional">(facultatif)</span></label><AppInput id="choir-text" maxLength={500} value={description} onChange={(event) => setDescription(event.target.value)} /></div>
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
        {onInvite ? <button type="button" className="text-action" onClick={onInvite}>Donner un nouveau code</button> : null}
        {onRemove ? <button type="button" className="text-action danger" onClick={onRemove}>Retirer cette chorale</button> : null}
      </div>
    </AppDialog>
  );
}

function InvitationDialog({ invitation, onClose }) {
  const [copied, setCopied] = useState('');
  return (
    <AppDialog
      open
      title={`Relier ${invitation.name}`}
      confirmLabel="Copier le code"
      cancelLabel="Fermer"
      onCancel={onClose}
      onConfirm={async () => setCopied((await copyText(invitation.token)) ? 'Code copié.' : 'La copie n’a pas marché : sélectionnez le code et copiez-le.')}
    >
      <div className="dialog-form">
        <p>Envoyez ce code au responsable, en privé. Il l’écrit dans Chorale Management, page « Informations de la chorale ». Le code sert une seule fois, jusqu’au {formatJour(invitation.expiresAt)}.</p>
        <div className="form-field"><label htmlFor="choir-code">Code d’invitation</label><AppInput id="choir-code" readOnly value={invitation.token} onFocus={(event) => event.target.select()} /></div>
        <p role="status">{copied}</p>
      </div>
    </AppDialog>
  );
}

export default function ChoirsPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const queryClient = useQueryClient();
  const [dialog, setDialog] = useState(null);
  const [info, setInfo] = useState('');
  const parishId = activeParish?.id;
  const canEdit = has(PERMISSIONS.CHOIR_MANAGE);
  const canInvite = has(PERMISSIONS.CHOIR_INVITE);
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['chorales', parishId],
    queryFn: async () => (await choirService.list(parishId)) || [],
    enabled: Boolean(parishId),
  });
  const save = useMutation({
    mutationFn: ({ action }) => action(),
    onSuccess: async (result, { done, choir }) => {
      await queryClient.invalidateQueries({ queryKey: ['chorales', parishId] });
      setInfo(done || '');
      setDialog(choir ? { type: 'invitation', invitation: { ...result, name: choir.nom } } : null);
    },
  });
  const open = (next) => { save.reset(); setInfo(''); setDialog(next); };
  const invite = (choir) => { open(null); save.mutate({ action: () => choirService.invite(choir.publicId), choir }); };

  return (
    <div className="stack">
      <PageHeader title="Chorales" actions={canEdit ? <AppButton onClick={() => open({ type: 'form' })}>Ajouter une chorale</AppButton> : null} />
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les chorales.</LoadError> : null}
      {save.error && !dialog ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !data.length ? <p className="muted" role="status">Aucune chorale pour l’instant.</p> : null}
      <ul className="rows">
        {(data || []).map((choir) => (
          <li key={choir.publicId} className="row-item">
            <div><p><strong>{choir.nom}</strong></p>{choir.description ? <small>{choir.description}</small> : null}{choir.linkedAt ? <small>Reliée le {formatDate(choir.linkedAt)}</small> : null}</div>
            {canInvite && !(choir.linkedAt && canEdit) ? <button type="button" className="text-action" aria-label={`${choir.linkedAt ? 'Nouveau code' : 'Relier'}, ${choir.nom}`} disabled={save.isPending} onClick={() => invite(choir)}>{choir.linkedAt ? 'Nouveau code' : 'Relier'}</button> : null}
            {canEdit ? <button type="button" className="text-action" aria-label={`Modifier ${choir.nom}`} onClick={() => open({ type: 'form', choir })}>Modifier</button> : null}
          </li>
        ))}
      </ul>
      {dialog?.type === 'form' ? (
        <ChoirDialog
          choir={dialog.choir}
          save={save}
          onClose={() => setDialog(null)}
          onInvite={dialog.choir?.linkedAt && canInvite ? () => invite(dialog.choir) : null}
          onRemove={dialog.choir ? () => open({ type: 'remove', choir: dialog.choir }) : null}
          onSubmit={(values) => save.mutate({
            action: () => (dialog.choir ? choirService.update(dialog.choir.publicId, values) : choirService.create(parishId, values)),
            done: dialog.choir ? 'Chorale modifiée.' : 'Chorale ajoutée.',
          })}
        />
      ) : null}
      {dialog?.type === 'remove' ? (
        <AppDialog open title={`Retirer « ${dialog.choir.nom} » ?`} confirmLabel="Oui, retirer" cancelLabel="Revenir" danger busy={save.isPending} onCancel={() => setDialog(null)} onConfirm={() => save.mutate({ action: () => choirService.remove(dialog.choir.publicId), done: 'Chorale retirée.' })}>
          <p>Elle n’apparaîtra plus dans la liste de la paroisse.</p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
      {dialog?.type === 'invitation' ? <InvitationDialog invitation={dialog.invitation} onClose={() => setDialog(null)} /> : null}
    </div>
  );
}
