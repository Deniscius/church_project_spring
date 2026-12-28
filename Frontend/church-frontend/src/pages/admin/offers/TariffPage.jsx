import React, { useState } from 'react';
import { useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import CheckLine from '../../../components/ui/CheckLine';
import ChoiceList from '../../../components/ui/ChoiceList';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import WeekDaySelector from '../../../components/ui/WeekDaySelector';
import { WEEK_DAYS } from '../../../constants/enums';
import { ROUTES } from '../../../constants/routes';
import { useOffers, useSettingSave } from '../../../hooks/queries/useParishSettings';
import { useTenant } from '../../../hooks/useTenant';
import { pricingService } from '../../../services/pricing.service';
import { freeNatures, NATURES } from '../../../utils/offers';
import { describeDays } from '../../../utils/weekDays';

const COUNTS = [
  { value: 1, label: 'Une messe' },
  { value: 3, label: 'Triduum, 3 messes', name: 'Triduum' },
  { value: 9, label: 'Neuvaine, 9 messes', name: 'Neuvaine' },
  { value: 30, label: 'Trentaine, 30 messes', name: 'Trentaine' },
];

/** Jours qui vont de soi pour ce tarif, parmi ceux de la demande. */
function usualDays(nature, typeDays) {
  const days = typeDays.filter((day) => (nature === 'SPECIALE' ? true : (day === 'DIMANCHE') === (nature === 'DOMINICALE')));
  return days.length ? days : typeDays;
}
const usualName = (nature, count) => COUNTS.find((item) => item.value === count)?.name || NATURES.find((item) => item.value === nature).label;

function TariffForm({ parishId, tariff, types, firstType }) {
  const navigate = useNavigate();
  const naturesOf = (type) => freeNatures(type.tariffs, tariff?.publicId);
  const open = types.filter((type) => naturesOf(type).length);
  const start = open.find((type) => type.publicId === (tariff?.typeDemandePublicId || firstType)) || open[0];
  const daysOf = (type) => (type?.joursCelebrationAutorises?.length ? type.joursCelebrationAutorises : WEEK_DAYS);
  const [form, setForm] = useState(() => {
    const allowed = daysOf(start);
    const nature = tariff?.natureForfait || naturesOf(start)[0].value;
    const saved = (tariff?.joursCelebrationAutorises || []).filter((day) => allowed.includes(day));
    return {
      type: start.publicId,
      nature,
      count: tariff ? tariff.nombreCelebration ?? '' : 1,
      span: tariff?.nombreJour ?? '',
      days: saved.length ? saved : usualDays(nature, allowed),
      amount: tariff ? String(Number(tariff.montantForfait)) : '',
      name: tariff?.nomForfait || '',
      label: tariff?.libelle || '',
      freeTime: tariff ? Boolean(tariff.heurePersonnalise) : nature === 'SPECIALE',
      shown: tariff?.isActive !== false,
    };
  });
  const [removing, setRemoving] = useState(false);
  const [problem, setProblem] = useState('');
  const save = useSettingSave(parishId);
  const change = (values) => { setProblem(''); setForm((current) => ({ ...current, ...values })); };
  const type = types.find((item) => item.publicId === form.type);
  const typeDays = daysOf(type);
  const changeNature = (nature, days = typeDays) => change({ nature, days: usualDays(nature, days), freeTime: nature === 'SPECIALE' || form.freeTime });
  const changeType = (publicId) => {
    const next = types.find((item) => item.publicId === publicId);
    const natures = naturesOf(next);
    change({ type: publicId });
    changeNature((natures.find((item) => item.value === form.nature) || natures[0]).value, daysOf(next));
  };
  const count = Number(form.count) || 1;
  const placeholder = usualName(form.nature, count);
  const back = (info) => navigate(ROUTES.REQUEST_TYPES, { state: { info } });

  const submit = (event) => {
    event.preventDefault();
    const missing = [
      [!Number(form.amount), 'Écrivez le prix.'],
      [!Number(form.count), 'Écrivez le nombre de messes.'],
      [!form.days.length, 'Choisissez au moins un jour.'],
      [form.span !== '' && Number(form.span) < count, 'La période doit contenir toutes les messes.'],
    ].find(([test]) => test);
    setProblem(missing ? missing[1] : '');
    if (missing) return;
    const payload = {
      ...(tariff?.codeForfait ? { codeForfait: tariff.codeForfait } : {}),
      nomForfait: form.name.trim() || placeholder,
      libelle: form.label.trim(),
      natureForfait: form.nature,
      montantForfait: Number(form.amount),
      nombreJour: form.span === '' ? count : Number(form.span),
      nombreCelebration: count,
      joursCelebrationAutorises: form.days,
      heurePersonnalise: form.freeTime,
      isActive: form.shown,
      typeDemandePublicId: form.type,
    };
    save.mutate(() => (tariff ? pricingService.update(tariff.publicId, payload) : pricingService.create(payload)), () => back(tariff ? 'Tarif modifié.' : 'Tarif ajouté.'));
  };
  const known = COUNTS.some((item) => item.value === Number(form.count));

  return (
    <form className="page-form" onSubmit={submit}>
      {open.length > 1 ? (
        <div className="form-field">
          <label htmlFor="tariff-type">Pour quelle demande ?</label>
          <select id="tariff-type" className="select" value={form.type} onChange={(event) => changeType(event.target.value)}>
            {open.map((item) => <option key={item.publicId} value={item.publicId}>{item.libelle}</option>)}
          </select>
        </div>
      ) : null}
      <div className="form-field">
        <label htmlFor="tariff-amount">Prix en F CFA</label>
        <AppInput id="tariff-amount" inputMode="numeric" autoComplete="off" value={form.amount} onChange={(event) => change({ amount: event.target.value.replace(/\D/g, '').slice(0, 9) })} />
      </div>
      <ChoiceList
        legend="Pour quelle messe ?"
        options={naturesOf(type)}
        value={form.nature}
        onChange={(nature) => changeNature(nature)}
      />
      <div className="form-field">
        <label htmlFor="tariff-count">Combien de messes ?</label>
        <select id="tariff-count" className="select" value={known ? form.count : 'autre'} onChange={(event) => change({ count: event.target.value === 'autre' ? '' : Number(event.target.value), span: '' })}>
          {COUNTS.map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}
          <option value="autre">Un autre nombre</option>
        </select>
      </div>
      {known ? null : (
        <div className="form-field">
          <label htmlFor="tariff-other">Nombre de messes</label>
          <AppInput id="tariff-other" inputMode="numeric" autoComplete="off" value={form.count} onChange={(event) => change({ count: event.target.value.replace(/\D/g, '').slice(0, 3) })} />
        </div>
      )}
      <div className="form-field">
        <label htmlFor="tariff-name">Nom vu par les fidèles <span className="optional">(facultatif)</span></label>
        <AppInput id="tariff-name" maxLength={150} placeholder={placeholder} value={form.name} onChange={(event) => change({ name: event.target.value })} />
      </div>
      <CheckLine label="Proposer aux fidèles" checked={form.shown} onChange={(shown) => change({ shown })} />
      <details className="more">
        <summary>Jours et heure : {describeDays(form.days) || 'à choisir'}</summary>
        <div>
          <span className="form-label">Jours possibles</span>
          <WeekDaySelector label="Jours possibles" value={form.days} availableDays={typeDays} onChange={(days) => change({ days })} />
        </div>
        <CheckLine label="Le fidèle peut proposer une autre heure" checked={form.freeTime} onChange={(freeTime) => change({ freeTime })} />
        {count > 1 ? (
          <div className="form-field">
            <label htmlFor="tariff-span">Messes à célébrer en combien de jours ?</label>
            <AppInput id="tariff-span" inputMode="numeric" autoComplete="off" placeholder={String(count)} value={form.span} onChange={(event) => change({ span: event.target.value.replace(/\D/g, '').slice(0, 3) })} />
          </div>
        ) : null}
        <div className="form-field">
          <label htmlFor="tariff-label">Précision affichée <span className="optional">(facultatif)</span></label>
          <AppInput id="tariff-label" value={form.label} onChange={(event) => change({ label: event.target.value })} />
        </div>
      </details>
      {problem || (save.error && !removing) ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      <div className="button-row">
        <AppButton type="submit" loading={save.isPending}>Enregistrer</AppButton>
        {tariff ? <button type="button" className="text-action danger" onClick={() => { save.reset(); setRemoving(true); }}>Supprimer ce tarif</button> : null}
      </div>
      {tariff ? (
        <AppDialog
          open={removing}
          title={`Supprimer « ${tariff.nomForfait} » ?`}
          confirmLabel="Oui, supprimer"
          cancelLabel="Revenir"
          danger
          busy={save.isPending}
          onCancel={() => setRemoving(false)}
          onConfirm={() => save.mutate(() => pricingService.remove(tariff.publicId), () => back('Tarif supprimé.'))}
        >
          <p>Les fidèles ne pourront plus le choisir. Les demandes déjà faites gardent leur prix.</p>
          {save.error ? <p className="alert-error" role="alert">{save.error.message}</p> : null}
        </AppDialog>
      ) : null}
    </form>
  );
}

export default function TariffPage() {
  const { id } = useParams();
  const [params] = useSearchParams();
  const { state: arrival } = useLocation();
  const { activeParish } = useTenant();
  const { data: offers, error, isFetching, refetch } = useOffers(activeParish?.id);
  const wanted = params.get('type');
  // Une demande tout juste ajoutée manque encore à la liste gardée en mémoire : on attend la nouvelle.
  const data = wanted && isFetching && !offers?.some((type) => type.publicId === wanted) ? undefined : offers;
  const tariff = id ? data?.flatMap((type) => type.tariffs.map((item) => ({ typeDemandePublicId: type.publicId, ...item }))).find((item) => item.publicId === id) : null;
  const full = data?.every((type) => !freeNatures(type.tariffs).length);
  return (
    <div className="stack">
      <PageHeader title={id ? 'Modifier un tarif' : 'Ajouter un tarif'} />
      {arrival?.info ? <p className="alert-success" role="status">{arrival.info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les tarifs.</LoadError> : null}
      {!data && !error ? <p className="muted">Chargement…</p> : null}
      {data && !data.length ? <p role="status">Ajoutez d’abord une demande, dans « Messes et tarifs ».</p> : null}
      {data?.length && !id && full ? <p role="status">Toutes les demandes ont déjà leurs trois tarifs. Modifiez-en un.</p> : null}
      {data && id && !tariff ? <p role="status">Ce tarif n’existe plus.</p> : null}
      {data?.length && (id ? tariff : !full) ? <TariffForm key={id || 'nouveau'} parishId={activeParish.id} tariff={tariff} types={data} firstType={wanted} /> : null}
    </div>
  );
}
