import React from 'react';
import PageHeader from '../../../components/ui/PageHeader';
import ScheduleForm from './ScheduleForm';

export default function CreateSchedulePage() {
  return (
    <div className="stack">
      <PageHeader title="Créer un horaire" subtitle="Une messe chaque semaine ou à une date précise." />
      <ScheduleForm />
    </div>
  );
}
