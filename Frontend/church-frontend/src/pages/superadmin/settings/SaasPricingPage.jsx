import React, { useState } from 'react';
import AppButton from '../../../components/ui/AppButton';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import CheckLine from '../../../components/ui/CheckLine';
import Chevron from '../../../components/ui/Chevron';
import LoadError from '../../../components/ui/LoadError';
import PageHeader from '../../../components/ui/PageHeader';
import { PERMISSIONS } from '../../../constants/roles';
import { usePlatformSave, useSubscriptionPlans } from '../../../hooks/queries/usePlatform';
import { usePermissions } from '../../../hooks/usePermissions';
import { planSaasService } from '../../../services/planSaas.service';
import { formatCurrency } from '../../../utils/formatCurrency';
import { months, offerLine } from '../../../utils/subscriptions';

const whole = (text) => (/^\d+$/.test(text.replace(/\s/g, '')) ? Number(text.replace(/\s/g, '')) : NaN);
/** Le code ne sert qu’au serveur : il est formé avec le nom et ne change plus. */
const codeFrom = (name, taken) => {
  const base = name.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toUpperCase().replace(/[^A-Z0-9]+/g, '_').replace(/^_|_$/g, '').slice(0, 26) || 'FORMULE';
  let code = base;
  for (let number = 2; taken.includes(code); number += 1) code = `${base}_${number}`;
  return code;
};

function PlanDialog({ plan, plans, save, onClose, onDone }) {
  const [form, setForm] = useState({
    nom: plan?.nom || '',
    description: plan?.description || '',
    montantXof: plan ? String(plan.montantXof) : '',
    dureeMois: plan ? String(plan.dureeMois) : '',
    ordreAffichage: String(plan?.ordreAffichage ?? Math.max(0, ...plans.map((item) => item.ordreAffichage || 0)) + 10),
    actif: plan ? Boolean(plan.actif) : true,
    featured: Boolean(plan?.featured),
  });
  const [problem, setProblem] = useState('');
  const set = (values) => { setProblem(''); setForm((current) => ({ ...current, ...values })); };
  const change = (name) => (event) => set({ [name]: event.target.value });
  const amount = whole(form.montantXof);
  const duration = whole(form.dureeMois);

  const submit = () => {
    const wrong = [
      [!form.nom.trim(), 'Écrivez le nom de la formule.'],
      [!(amount > 0), 'Écrivez le prix en francs, sans virgule.'],
      [!(duration > 0), 'Écrivez la durée en mois.'],
      [Number.isNaN(whole(form.ordreAffichage)), 'La place dans la liste est un nombre.'],
    ].find(([test]) => test);
    setProblem(wrong ? wrong[1] : '');
    if (wrong) return;
    const values = { nom: form.nom.trim(), description: form.description.trim() || null, montantXof: amount, dureeMois: duration, actif: form.actif, featured: form.actif && form.featured, ordreAffichage: whole(form.ordreAffichage) };
    save.mutate(
      () => (plan ? planSaasService.update(plan.publicId, values) : planSaasService.create({ code: codeFrom(values.nom, plans.map((item) => item.code)), ...values })),
      () => onDone(plan ? 'Formule modifiée.' : `La formule « ${values.nom} » est ajoutée.`),
    );
  };

  return (
    <AppDialog open size="lg" title={plan ? 'Modifier la formule' : 'Ajouter une formule'} confirmLabel={plan ? 'Enregistrer' : 'Ajouter'} cancelLabel="Revenir" busy={save.isPending} onCancel={onClose} onConfirm={submit}>
      <div className="dialog-form">
        <div className="form-field"><label htmlFor="plan-name">Nom</label><AppInput id="plan-name" maxLength={100} autoComplete="off" value={form.nom} onChange={change('nom')} /></div>
        <div className="field-pair">
          <div className="form-field"><label htmlFor="plan-price">Prix en F CFA</label><AppInput id="plan-price" inputMode="numeric" maxLength={12} autoComplete="off" value={form.montantXof} onChange={change('montantXof')} /></div>
          <div className="form-field">
            <label htmlFor="plan-duration">Durée en mois</label>
            <AppInput id="plan-duration" inputMode="numeric" maxLength={3} autoComplete="off" aria-describedby="plan-duration-hint" value={form.dureeMois} onChange={change('dureeMois')} />
            <small id="plan-duration-hint">{amount > 0 && duration > 1 ? `Soit ${formatCurrency(Math.round(amount / duration))} par mois` : ''}</small>
          </div>
        </div>
        <div className="form-field"><label htmlFor="plan-text">Description <span className="optional">(facultatif)</span></label><textarea id="plan-text" className="input" rows={2} maxLength={300} value={form.description} onChange={change('description')} /></div>
        <CheckLine label="Proposée aux paroisses" checked={form.actif} onChange={(actif) => set({ actif })} />
        {form.actif ? <CheckLine label="Recommandée" hint="Une seule formule à la fois est mise en avant." checked={form.featured} onChange={(featured) => set({ featured })} /> : null}
        <details className="more">
          <summary>Place dans la liste</summary>
          <div className="form-field"><label htmlFor="plan-order">Le plus petit nombre passe en premier</label><AppInput id="plan-order" inputMode="numeric" maxLength={6} value={form.ordreAffichage} onChange={change('ordreAffichage')} /></div>
        </details>
        {plan ? <p className="muted">Les abonnements déjà payés gardent leur prix et leur durée.</p> : null}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}

const planState = (plan) => (!plan.actif ? 'N’est plus proposée' : plan.featured ? 'Recommandée' : '');

export default function SaasPricingPage() {
  const { has } = usePermissions();
  const canEdit = has(PERMISSIONS.SAAS_PLAN_MANAGE);
  const { data, isLoading, error, refetch } = useSubscriptionPlans();
  const save = usePlatformSave();
  const [dialog, setDialog] = useState(null);
  const [info, setInfo] = useState('');
  const open = (next) => { save.reset(); setInfo(''); setDialog(next); };
  const line = (plan) => (
    <>
      <span><strong>{plan.nom}</strong><small>{offerLine(plan)}{plan.dureeMois > 1 ? `, soit ${formatCurrency(Math.round(plan.montantXof / plan.dureeMois))} par mois` : ''}</small></span>
      <span className="row-side row-state">{planState(plan)}</span>
    </>
  );

  return (
    <div className="stack">
      <PageHeader title="Formules d’abonnement" subtitle="Ce que les paroisses paient pour utiliser Missanye" actions={canEdit ? <AppButton onClick={() => open({})}>Ajouter une formule</AppButton> : null} />
      {info ? <p className="alert-success" role="status">{info}</p> : null}
      {error ? <LoadError onRetry={refetch}>Impossible d’afficher les formules.</LoadError> : null}
      {isLoading ? <p className="muted">Chargement…</p> : null}
      {data && !data.length ? <p className="muted" role="status">Aucune formule pour l’instant.</p> : null}
      <ul className="rows">
        {(data || []).map((plan) => (
          <li key={plan.publicId}>
            {canEdit
              ? <button type="button" className="row-link row-link--wide" aria-label={`Modifier ${plan.nom}, ${plan.montantXof} francs pour ${months(plan.dureeMois)}`} onClick={() => open({ plan })}>{line(plan)}<Chevron /></button>
              : <div className="row-link row-link--wide">{line(plan)}</div>}
          </li>
        ))}
      </ul>
      {dialog ? <PlanDialog plan={dialog.plan} plans={data || []} save={save} onClose={() => setDialog(null)} onDone={(text) => { setDialog(null); setInfo(text); }} /> : null}
    </div>
  );
}
