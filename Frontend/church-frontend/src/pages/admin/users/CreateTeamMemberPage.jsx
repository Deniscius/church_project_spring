import React from 'react';
import PageHeader from '../../../components/ui/PageHeader';
import TeamMemberForm from './TeamMemberForm';

export default function CreateTeamMemberPage() {
  return (
    <div className="stack">
      <PageHeader
        title="Nouveau membre"
        subtitle="Un compte pour travailler dans votre paroisse."
      />
      <TeamMemberForm />
    </div>
  );
}
