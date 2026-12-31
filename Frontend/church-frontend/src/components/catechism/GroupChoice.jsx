import React from 'react';
import { meetingText } from '../../utils/catechism';
import { plural } from '../../utils/programs';
import ViewTabs from '../ui/ViewTabs';

export default function GroupChoice({ groups, value, onChange }) {
  const chosen = groups.find(({ id }) => id === value);
  return (
    <div className="form-field">
      <span className="field-label">Groupe</span>
      <ViewTabs label="Groupe" options={groups.map(({ id, name }) => ({ value: id, label: name }))} value={value} onChange={onChange} />
      {chosen ? <small className="muted" role="status">{meetingText(chosen)}. {plural(chosen.people, 'inscrit')}.</small> : null}
    </div>
  );
}
