import React from 'react';
import { useNavigate } from 'react-router-dom';
import PageHeader from '../../../components/ui/PageHeader';
import { useTenant } from '../../../hooks/useTenant';
import EventForm from './EventForm';
import './liturgy.css';

export default function NewOfficePage() {
  const { activeParish } = useTenant();
  const navigate = useNavigate();
  return (
    <div className="stack">
      <PageHeader
        title="Ajouter un office"
        subtitle="Adoration, confessions, réunion… Les messes viennent déjà des horaires."
        backTo="/admin/liturgie"
        backLabel="Équipes liturgiques"
      />
      {activeParish?.id ? (
        <EventForm
          parishId={activeParish.id}
          event={{ kind: 'ADORATION', place: activeParish.name }}
          confirmLabel="Ajouter et former l’équipe"
          onSaved={(saved, id) => navigate(id ? `/admin/liturgie/${saved.startsAt.slice(0, 10)}/${id}` : `/admin/liturgie?mois=${saved.startsAt.slice(0, 7)}`, { replace: true })}
        />
      ) : null}
    </div>
  );
}
