import React, { useState } from 'react';
import AppDialog from '../../../components/ui/AppDialog';
import AppInput from '../../../components/ui/AppInput';
import TimePicker from '../../../components/ui/TimePicker';
import { formatJour } from '../../../utils/formatDate';

/** Reporter une seule date. L’heure habituelle reste, sauf si on en choisit une autre. */
export default function MoveDialog({ item, busy, error, onSubmit, onClose }) {
  const [date, setDate] = useState('');
  const [time, setTime] = useState(item.time?.slice(0, 5) || '');
  return (
    <AppDialog open size="lg" title={`Reporter « ${item.title} »`} confirmLabel="Reporter" busy={busy} onCancel={onClose} onConfirm={() => onSubmit({ outcome: 'MOVED', movedTo: date || null, movedTime: date ? time || null : null })}>
      <div className="dialog-form">
        <p className="muted">Prévue {formatJour(item.date)}. Les autres dates ne changent pas.</p>
        <div className="form-field"><label htmlFor="move-date">Nouvelle date <span className="optional">(laissez vide si elle n’est pas connue)</span></label><AppInput id="move-date" type="date" value={date} onChange={(event) => setDate(event.target.value)} /></div>
        {date ? <div className="form-field"><span className="field-label">Heure</span><TimePicker label="Nouvelle heure" value={time} onChange={setTime} /></div> : null}
        {error ? <p className="alert-error" role="alert">{error.message}</p> : null}
      </div>
    </AppDialog>
  );
}
