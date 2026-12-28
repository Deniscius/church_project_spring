import React, { useState } from 'react';
import AppDialog from '../../../components/ui/AppDialog';

/**
 * Fiche de la vie pastorale : ajout ou modification.
 * check(values) rend le message de ce qui manque ; twin(values) signale un nom déjà pris.
 */
export default function CardDialog({ kind, card, imported, start, title, check, twin, prepare = (values) => values, save, onClose, children }) {
  const [values, setValues] = useState(() => ({ ...start, ...card?.values }));
  const [ids] = useState(() => ({ operationId: crypto.randomUUID(), entityId: card?.id || crypto.randomUUID() }));
  const [problem, setProblem] = useState('');
  const [warned, setWarned] = useState('');
  const change = (next) => { setProblem(''); setValues((current) => ({ ...current, ...next })); };
  const known = Boolean(card?.id);

  const submit = () => {
    const missing = check(values);
    if (missing) { setProblem(missing); return; }
    const double = twin?.(values, card?.id);
    if (double && warned !== double) { setWarned(double); return; }
    const command = { ...ids, kind, version: card?.version ?? 0, values: prepare(values) };
    save.mutate(imported ? ['/import/confirmer', 'POST', [command]] : ['/operations', 'POST', command]);
  };

  return (
    <AppDialog
      open
      title={title}
      confirmLabel={warned ? 'Enregistrer quand même' : known ? 'Enregistrer' : 'Ajouter'}
      cancelLabel="Revenir"
      size="lg"
      busy={save.isPending}
      onCancel={onClose}
      onConfirm={submit}
    >
      <div className="dialog-form">
        {children(values, change, known)}
        {warned ? <p className="due" role="status">{warned}</p> : null}
        {problem || save.error ? <p className="alert-error" role="alert">{problem || save.error.message}</p> : null}
      </div>
    </AppDialog>
  );
}
