import React from 'react';
import { useSearchParams } from 'react-router-dom';
import PageHeader from '../../../components/ui/PageHeader';
import ViewTabs from '../../../components/ui/ViewTabs';
import { PERMISSIONS } from '../../../constants/roles';
import { useCaisse } from '../../../hooks/queries/useCaisse';
import { usePermissions } from '../../../hooks/usePermissions';
import { useTenant } from '../../../hooks/useTenant';
import CashRegister from './CashRegister';
import OnlineMoney from './OnlineMoney';

const TABS = [
  { value: 'en-ligne', label: 'Payé en ligne' },
  { value: 'especes', label: 'Espèces au secrétariat' },
];

export default function ParishTreasuryPage() {
  const { activeParish } = useTenant();
  const { has } = usePermissions();
  const [params, setParams] = useSearchParams();
  // La personne qui tient le guichet vient d’abord vérifier sa caisse.
  const usual = has(PERMISSIONS.PAYMENT_MANAGE) && !has(PERMISSIONS.PARISH_SETTINGS_MANAGE) ? 'especes' : 'en-ligne';
  const tab = TABS.some((item) => item.value === params.get('vue')) ? params.get('vue') : usual;

  const { data: cash } = useCaisse(activeParish?.id);
  const waiting = has(PERMISSIONS.TREASURY_MANAGE) ? cash?.aRecevoir.length : 0;
  const tabs = TABS.map((item) => (item.value === 'especes' && waiting ? { ...item, label: `${item.label} (${waiting} à recevoir)` } : item));

  return (
    <div className="stack">
      <PageHeader title="Trésorerie" />
      <ViewTabs label="Argent affiché" options={tabs} value={tab} onChange={(vue) => setParams({ vue }, { replace: true })} />
      {activeParish?.id && tab === 'en-ligne' ? <OnlineMoney parishId={activeParish.id} /> : null}
      {activeParish?.id && tab === 'especes' ? <CashRegister parishId={activeParish.id} /> : null}
    </div>
  );
}
