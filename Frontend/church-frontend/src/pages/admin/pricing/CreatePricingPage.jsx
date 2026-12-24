import React from 'react';
import PageHeader from '../../../components/ui/PageHeader';
import PricingForm from './PricingForm';

export default function CreatePricingPage() {
  return (
    <div className="stack">
      <PageHeader title="Créer un forfait" subtitle="Un montant proposé aux fidèles pour un type de demande." />
      <PricingForm />
    </div>
  );
}
