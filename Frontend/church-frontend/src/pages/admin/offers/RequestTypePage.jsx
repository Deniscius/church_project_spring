import React, { useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import AppTextarea from '../../../components/ui/AppTextarea';
import CheckLine from '../../../components/ui/CheckLine';
import ChoiceList from '../../../components/ui/ChoiceList';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import WeekDaySelector from '../../../components/ui/WeekDaySelector';
import { PRIMARY_REQUEST_TYPE_OPTIONS, WEEK_DAYS } from '../../../constants/enums';
import { ROUTES } from '../../../constants/routes';
import { useSettingSave } from '../../../hooks/queries/useParishSettings';
import { useTenant } from '../../../hooks/useTenant';
import { requestTypeService } from '../../../services/requestType.service';
import { delayOptions } from '../../../utils/offers';

function RequestTypeForm({ parishId, type }) {
  const navigate = useNavigate();
  const [form, setForm] = useState(() => ({
    libelle: type?.libelle || '',
    description: type?.description || '',
    typeDemandeEnum: type?.typeDemandeEnum || 'EUCHARISTIE',
    isActive: type?.isActive !== false,
    delaiMinimumHeures: type?.delaiMinimumHeures ?? 24,
    joursCelebrationAutorises: type?.joursCelebrationAutorises?.length ? type.joursCelebrationAutorises : WEEK_DAYS,
  }));
  const [removing, setRemoving] = useState(false);
  const [problem, setProblem] = useState('');
  const save = useSettingSave(parishId);
  const field = (name) => (value) => setForm((current) => ({ ...current, [name]: value }));
  const back = (info) => navigate(ROUTES.REQUEST_TYPES, { state: { info } });

  const submit = (event) => {
    event.preventDefault();
    if (!form.libelle.trim()) { setProblem('Écrivez le nom.'); return; }
    if (!form.joursCelebrationAutorises.length) { setProblem('Choisissez au moins un jour.'); return; }
    setProblem('');
    const payload = { ...form, libelle: form.libelle.trim(), paroissePublicId: parishId };
    save.mutate(() => (type ? requestTypeService.update(type.publicId, payload) : requestTypeService.create(payload)), 
      // Sans tarif, une demande reste invisible : on enchaîne sur son prix.
      (saved) => (type || !saved?.publicId
        ? back(type ? 'Demande modifiée.' : 'Demande ajoutée.')
        : navigate(`${ROUTES.PRICING_CREATE}?type=${saved.publicId}`, { replace: true, state: { info: `« ${payload.libelle} » est ajoutée. Indiquez maintenant son prix.` } })));
  };

  return (
    <form className="page-form" onSubmit={submit}>
      <div className="form-field">
        <label htmlFor="type-name">Nom vu par les fidèles</label>
        <AppInput id="type-name" maxLength={150} placeholder="Ex. Intention de messe" value={form.libelle} onChange={(event) => field('libelle')(event.target.value)} />
      </div>
      <div>
        <span className="form-label">Jours possibles</span>
        <WeekDaySelector label="Jours possibles" value={form.joursCelebrationAutorises} onChange={field('joursCelebrationAutorises')} />
        <p className="field-hint">Les fêtes ajoutées à une date précise s’ajoutent à ces jours.</p>
      </div>
      <div className="form-field">
        <label htmlFor="type-delay">Jusqu’à quand peut-on demander ?</label>
        <select id="type-delay" className="select" value={form.delaiMinimumHeures} onChange={(event) => field('delaiMinimumHeures')(Number(event.target.value))}>
          {delayOptions(form.delaiMinimumHeures).map((delay) => <option key={delay.value} value={delay.value}>{delay.label}</option>)}
        </select>
      </div>
      <CheckLine label="Proposer aux fidèles" checked={form.isActive} onChange={field('isActive')} />
      <details className="more">
        <summary>Plus de réglages</summary>
        <div className="form-field">
          <label htmlFor="type-description">Description <span className="optional">(facultatif)</span></label>
          <AppTextarea id="type-description" rows={3} value={form.description} onChange={(event) => field('description')(event.target.value)} />
        </div>
        <ChoiceList legend="Catégorie" options={PRIMARY_REQUEST_TYPE_OPTIONS} value={form.typeDemandeEnum} onChange={field('typeDemandeEnum')} />
      </details>
      {problem || (save.error && !removing) ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row">
        <AppButton type="submit" loading={save.isPending}>{type ? 'Enregistrer' : 'Continuer vers le prix'}</AppButton>
        {type ? <button type="button" className="text-action danger" onClick={() => { save.reset(); setRemoving(true); }}>Supprimer</button> : null}
      </div>
      {type ? (
        <AppDialog
          open={removing}
          title={`Supprimer « ${type.libelle} » ?`}
          confirmLabel="Oui, supprimer"
          cancelLabel="Revenir"
          danger
          busy={save.isPending}
          onCancel={() => setRemoving(false)}
          onConfirm={() => save.mutate(() => requestTypeService.remove(type.publicId), () => back('Demande supprimée.'))}
        >
          <p>Les fidèles ne pourront plus la choisir. Les demandes déjà faites sont gardées.</p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
    </form>
  );
}

export default function RequestTypePage() {
  const { id } = useParams();
  const { activeParish } = useTenant();
  const { data, error, refetch } = useQuery({
    queryKey: ['fiche', 'type-demande', id],
    queryFn: () => requestTypeService.getById(id),
    enabled: Boolean(id),
    refetchOnWindowFocus: false,
  });
  return (
    <div className="stack">
      <PageHeader title={id ? 'Modifier une demande' : 'Ajouter une demande'} />
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher cette demande.</LoadError> : null}
      {id && !data && !error ? <p className="muted">Chargement…</p> : null}
      {activeParish?.id && (!id || data) ? <RequestTypeForm key={id || 'nouveau'} parishId={activeParish.id} type={data} /> : null}
    </div>
  );
}
