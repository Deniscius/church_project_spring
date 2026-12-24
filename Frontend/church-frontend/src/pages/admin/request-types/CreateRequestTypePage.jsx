import React from 'react';
import PageHeader from '../../../components/ui/PageHeader';
import RequestTypeForm from './RequestTypeForm';

export default function CreateRequestTypePage() {
  return (
    <div className="stack">
      <PageHeader title="Créer un type de demande" subtitle="Un nouveau choix proposé aux fidèles." />
      <RequestTypeForm />
    </div>
  );
}
