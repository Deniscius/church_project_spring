import React from 'react';
import { useParams } from 'react-router-dom';
import PageHeader from '../../../components/ui/PageHeader';
import TeamMemberForm from './TeamMemberForm';

export default function EditTeamMemberPage() {
  const { id } = useParams();

  return (
    <div className="stack">
      <PageHeader
        title="Modifier un membre"
        subtitle="Son rôle et l’activation de son compte."
      />
      <TeamMemberForm userId={id} />
    </div>
  );
}
