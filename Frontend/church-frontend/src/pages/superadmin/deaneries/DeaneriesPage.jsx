import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { ROUTES } from '../../../constants/routes';
import { useDeaneries, useParishes, usePlatformSave } from '../../../hooks/queries/usePlatform';
import { deaneryService } from '../../../services/deanery.service';

function DeaneryDialog({ deanery, nextRank, canRemove, save, onClose, onDone }) {
  const [name, setName] = useState(deanery?.nom || '');
  const [description, setDescription] = useState(deanery?.description || '');
  const [rank, setRank] = useState(String(deanery?.rang ?? nextRank));
  const [problem, setProblem] = useState('');
  const submit = () => {
    if (name.trim().length < 2) { setProblem('Écrivez le nom du doyenné.'); return; }
    if (rank.trim() && !/^[1-9]\d{0,3}$/.test(rank.trim())) { setProblem('La place dans la liste est un nombre, à partir de 1.'); return; }
    setProblem('');
    const values = { nom: name.trim(), description: description.trim() || null, rang: rank.trim() ? Number(rank) : null };
    save.mutate(() => (deanery ? deaneryService.update(deanery.publicId, values) : deaneryService.create(values)), () => onDone(deanery ? 'Doyenné modifié.' : `${name.trim()} est ajouté.`));
  };
  return (
    <AppDialog open title={deanery ? 'Modifier le doyenné' : 'Ajouter un doyenné'} confirmLabel={deanery ? 'Enregistrer' : 'Ajouter'} cancelLabel="Revenir" busy={save.isPending} onCancel={onClose} onConfirm={submit}>
      <div className="dialog-form">
        <div className="form-field"><label htmlFor="deanery-name">Nom</label><AppInput id="deanery-name" maxLength={400} value={name} onChange={(event) => setName(event.target.value)} /></div>
        <div className="form-field"><label htmlFor="deanery-text">Description <span className="optional">(facultatif)</span></label><AppInput id="deanery-text" maxLength={500} value={description} onChange={(event) => setDescription(event.target.value)} /></div>
        <div className="form-field"><label htmlFor="deanery-rank">Place dans la liste</label><AppInput id="deanery-rank" inputMode="numeric" maxLength={4} value={rank} onChange={(event) => setRank(event.target.value)} /></div>
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
        {canRemove ? <button type="button" className="text-action danger" disabled={save.isPending} onClick={() => save.mutate(() => deaneryService.remove(deanery.publicId), () => onDone(`${deanery.nom} est retiré.`))}>Retirer ce doyenné vide</button> : null}
      </div>
    </AppDialog>
  );
}

export default function DeaneriesPage() {
  const { data, isLoading, error, refetch } = useDeaneries();
  const { data: parishes } = useParishes();
  const save = usePlatformSave();
  const [dialog, setDialog] = useState(null);
  const [info, setInfo] = useState('');
  const count = (id) => (parishes || []).filter((parish) => parish.doyennePublicId === id).length;
  const open = (next) => { save.reset(); setInfo(''); setDialog(next); };

  return (
    <div className="stack">
      <PageHeader title="Doyennés" actions={<AppButton onClick={() => open({})}>Ajouter un doyenné</AppButton>} />
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les doyennés.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !data.length ? <p className="muted" role="status">Aucun doyenné pour l’instant.</p> : null}
      <ul className="rows">
        {(data || []).map((deanery) => {
          const parishCount = count(deanery.publicId);
          return (
            <li key={deanery.publicId} className="row-item">
              <div><p><strong>{deanery.nom}</strong></p>{deanery.description ? <small>{deanery.description}</small> : null}</div>
              {parishCount ? <Link className="text-action" to={ROUTES.PARISHES} state={{ doyenneId: deanery.publicId }}>{parishCount} paroisse{parishCount > 1 ? 's' : ''}</Link> : null}
              <button type="button" className="text-action" aria-label={`Modifier ${deanery.nom}`} onClick={() => open({ deanery })}>Modifier</button>
            </li>
          );
        })}
      </ul>
      {dialog ? (
        <DeaneryDialog
          deanery={dialog.deanery}
          nextRank={Math.max(0, ...(data || []).map((item) => item.rang || 0)) + 1}
          canRemove={Boolean(dialog.deanery && parishes && !count(dialog.deanery.publicId))}
          save={save}
          onClose={() => setDialog(null)}
          onDone={(text) => { setDialog(null); setInfo(text); }}
        />
      ) : null}
    </div>
  );
}
