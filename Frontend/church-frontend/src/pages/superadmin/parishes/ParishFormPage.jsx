import React, { useState } from 'react';
import { useLocation, useNavigate, useParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import AppButton from '../../../components/ui/AppButton';
import AppInput from '../../../components/ui/AppInput';
import EmailInput from '../../../components/ui/EmailInput';
import AppSelect from '../../../components/ui/AppSelect';
import BankNameField from '../../../components/ui/BankNameField';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { ROUTES } from '../../../constants/routes';
import { useDeaneries, usePlatformSave } from '../../../hooks/queries/usePlatform';
import { parishService } from '../../../services/parish.service';
import { emailError } from '../../../utils/email';
import { isMadeUpEmail } from '../../../utils/madeUpEmail';
import { validateRibTogo } from '../../../utils/ribTogo';

function ParishForm({ parish, deaneryId }) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { data: deaneries = [] } = useDeaneries();
  const save = usePlatformSave();
  const [problem, setProblem] = useState('');
  const [form, setForm] = useState({
    nom: parish?.nom || '',
    adresse: parish?.adresse || '',
    telephone: parish?.telephone || '',
    email: isMadeUpEmail(parish?.email) ? '' : parish?.email || '',
    doyennePublicId: parish?.doyennePublicId || deaneryId || '',
    nomBanque: parish?.nomBanque || '',
    titulaireCompte: parish?.titulaireCompte || '',
    ibanOrRib: parish?.ibanOrRib || '',
  });
  const set = (values) => { setProblem(''); setForm((current) => ({ ...current, ...values })); };
  const change = (name) => (event) => set({ [name]: event.target.value });

  const submit = (event) => {
    event.preventDefault();
    const rib = form.ibanOrRib.trim() ? validateRibTogo(form.ibanOrRib, form.nomBanque) : { valid: true, normalized: null };
    const wrong = [
      [form.nom.trim().length < 2, 'Écrivez le nom de la paroisse.'],
      [!form.doyennePublicId, 'Choisissez le doyenné.'],
      [form.adresse.trim().length < 3, 'Écrivez l’adresse : le quartier et la ville suffisent.'],
      [emailError(form.email), emailError(form.email)],
      [!rib.valid, rib.message],
    ].find(([test]) => test);
    setProblem(wrong ? wrong[1] : '');
    if (wrong) return;
    const values = {
      nom: form.nom.trim(),
      adresse: form.adresse.trim(),
      email: form.email.trim() || null,
      telephone: form.telephone.trim() || null,
      doyennePublicId: form.doyennePublicId,
      nomBanque: form.nomBanque.trim() || null,
      titulaireCompte: form.titulaireCompte.trim() || null,
      ibanOrRib: rib.normalized,
    };
    save.mutate(() => (parish ? parishService.update(parish.publicId, values) : parishService.create(values)), (saved) => {
      queryClient.removeQueries({ queryKey: ['fiche', 'paroisse', saved.publicId] });
      navigate(`${ROUTES.PARISHES}/${saved.publicId}`, { replace: true, state: { info: parish ? 'Modification enregistrée.' : `${saved.nom} est ajoutée.` } });
    });
  };

  return (
    <form className="page-form" onSubmit={submit}>
      <div className="form-field"><label htmlFor="parish-name">Nom de la paroisse</label><AppInput id="parish-name" maxLength={100} autoComplete="off" value={form.nom} onChange={change('nom')} /></div>
      <div className="form-field">
        <label htmlFor="parish-deanery">Doyenné</label>
        <AppSelect id="parish-deanery" searchable placeholder="Choisir…" value={form.doyennePublicId} onChange={(doyennePublicId) => set({ doyennePublicId })} options={deaneries.map((item) => ({ value: item.publicId, label: item.nom }))} />
      </div>
      <div className="form-field">
        <label htmlFor="parish-address">Adresse</label>
        <AppInput id="parish-address" maxLength={200} autoComplete="off" aria-describedby="parish-address-hint" value={form.adresse} onChange={change('adresse')} />
        <small id="parish-address-hint">Le quartier et la ville suffisent.</small>
      </div>
      <div className="form-field"><label htmlFor="parish-phone">Téléphone <span className="optional">(facultatif)</span></label><AppInput id="parish-phone" type="tel" maxLength={50} autoComplete="off" value={form.telephone} onChange={change('telephone')} /></div>
      <EmailInput id="parish-email" optional autoComplete="off" value={form.email} onChange={(email) => set({ email })} hint="L’adresse que le secrétariat lit vraiment. La paroisse peut aussi l’ajouter elle-même." />
      <details className="more" open={Boolean(parish?.ibanOrRib)}>
        <summary>Compte bancaire, pour recevoir les virements</summary>
        <div className="dialog-form">
          <div className="form-field"><label htmlFor="parish-holder">Titulaire du compte</label><AppInput id="parish-holder" maxLength={150} autoComplete="off" value={form.titulaireCompte} onChange={change('titulaireCompte')} /></div>
          <div className="form-field"><label htmlFor="bank-name">Banque</label><BankNameField id="bank-name" value={form.nomBanque} onChange={(nomBanque) => set({ nomBanque })} /></div>
          <div className="form-field">
            <label htmlFor="parish-rib">RIB ou IBAN</label>
            <AppInput id="parish-rib" maxLength={80} spellCheck={false} autoComplete="off" aria-describedby="parish-rib-hint" value={form.ibanOrRib} onChange={change('ibanOrRib')} />
            <small id="parish-rib-hint">Commence par TG, 24 ou 28 caractères. La paroisse peut aussi l’écrire elle-même.</small>
          </div>
        </div>
      </details>
      {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row"><AppButton type="submit" loading={save.isPending}>{parish ? 'Enregistrer' : 'Ajouter la paroisse'}</AppButton></div>
    </form>
  );
}

export default function ParishFormPage() {
  const { id } = useParams();
  const { state: arrival } = useLocation();
  const { data: parish, error, refetch } = useQuery({ queryKey: ['fiche', 'paroisse', id], queryFn: () => parishService.getById(id), enabled: Boolean(id), refetchOnWindowFocus: false });
  return (
    <div className="stack">
      <PageHeader title={id ? `Modifier ${parish?.nom || 'la paroisse'}` : 'Ajouter une paroisse'} backTo={id ? `${ROUTES.PARISHES}/${id}` : ROUTES.PARISHES} backLabel={id ? parish?.nom : 'Paroisses'} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher cette paroisse.</LoadError> : null}
      {id && !parish && !error ? <p className="muted">Chargement…</p> : null}
      {!id || parish ? <ParishForm key={id} parish={parish} deaneryId={arrival?.doyenneId} /> : null}
    </div>
  );
}
