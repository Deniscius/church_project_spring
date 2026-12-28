import React, { useState } from 'react';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import Chevron from '../../../components/ui/Chevron';
import ChoiceList from '../../../components/ui/ChoiceList';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { usePaymentTypes, usePlatformSave } from '../../../hooks/queries/usePlatform';
import { paymentTypeService } from '../../../services/paymentType.service';

const MODES = [
  { value: 'TMONEY', label: 'TMoney' },
  { value: 'FLOOZ', label: 'Flooz' },
  { value: 'CARTE', label: 'Carte bancaire' },
  { value: 'ESPECES', label: 'Espèces, à la paroisse seulement' },
];
const modeLabel = (mode) => MODES.find((item) => item.value === mode)?.label || mode;

function TypeDialog({ type, modes, save, onClose, onDone }) {
  const [name, setName] = useState(type?.libelle || '');
  const [mode, setMode] = useState(type?.mode || modes[0].value);
  const [problem, setProblem] = useState('');
  const submit = () => {
    if (!name.trim()) { setProblem('Écrivez le nom que verront les fidèles.'); return; }
    setProblem('');
    const values = { libelle: name.trim(), mode };
    save.mutate(() => (type ? paymentTypeService.update(type.publicId, values) : paymentTypeService.create(values)), () => onDone(type ? 'Moyen de paiement modifié.' : 'Moyen de paiement ajouté.'));
  };
  return (
    <AppDialog open title={type ? 'Modifier le moyen de paiement' : 'Ajouter un moyen de paiement'} confirmLabel={type ? 'Enregistrer' : 'Ajouter'} cancelLabel="Revenir" busy={save.isPending} onCancel={onClose} onConfirm={submit}>
      <div className="dialog-form">
        <div className="form-field"><label htmlFor="payment-name">Nom affiché</label><AppInput id="payment-name" maxLength={100} autoComplete="off" value={name} onChange={(event) => setName(event.target.value)} /></div>
        {modes.length > 1 ? <ChoiceList legend="Comment l’argent est reçu" options={modes} value={mode} onChange={setMode} /> : <p className="muted">{modes[0].label}</p>}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
        {type ? <button type="button" className="text-action danger" disabled={save.isPending} onClick={() => save.mutate(() => paymentTypeService.remove(type.publicId), () => onDone(`${type.libelle} est retiré.`))}>Retirer ce moyen de paiement</button> : null}
      </div>
    </AppDialog>
  );
}

export default function PaymentTypesPage() {
  const { data, isLoading, error, refetch } = usePaymentTypes();
  const save = usePlatformSave();
  const [dialog, setDialog] = useState(null);
  const [info, setInfo] = useState('');
  const open = (next) => { save.reset(); setInfo(''); setDialog(next); };
  // Un seul moyen de paiement par façon de recevoir l’argent.
  const free = data ? MODES.filter((mode) => !data.some((type) => type.mode === mode.value)) : [];
  const rows = [...(data || [])].sort((a, b) => a.libelle.localeCompare(b.libelle, 'fr'));

  return (
    <div className="stack">
      <PageHeader title="Moyens de paiement" subtitle="Ce que les fidèles et les secrétariats peuvent choisir" actions={free.length ? <AppButton onClick={() => open({})}>Ajouter un moyen</AppButton> : null} />
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les moyens de paiement.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !data.length ? <p className="muted" role="status">Aucun moyen de paiement pour l’instant.</p> : null}
      <ul className="rows">
        {rows.map((type) => (
          <li key={type.publicId}>
            <button type="button" className="row-link" onClick={() => open({ type })}><span><strong>{type.libelle}</strong>{modeLabel(type.mode) === type.libelle ? null : <small>{modeLabel(type.mode)}</small>}</span><Chevron /></button>
          </li>
        ))}
      </ul>
      {dialog ? <TypeDialog type={dialog.type} modes={MODES.filter((mode) => mode.value === dialog.type?.mode || free.includes(mode))} save={save} onClose={() => setDialog(null)} onDone={(text) => { setDialog(null); setInfo(text); }} /> : null}
    </div>
  );
}
