import React, { useState } from 'react';
import { useToast } from '../../contexts/toast.context';
import { copyText } from '../../utils/clipboard';

/** Code de suivi, avec un bouton pour le copier. */
export default function CopyCode({ code, label = 'Code' }) {
  const toast = useToast();
  const [copied, setCopied] = useState(false);

  const copy = async () => {
    if (await copyText(code)) {
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2500);
    } else {
      toast.error('Impossible de copier le code. Notez-le.');
    }
  };

  return (
    <div className="copy-code">
      <span className="muted">{label}</span>
      <strong>{code}</strong>
      <button type="button" className="text-button" onClick={copy} aria-live="polite">
        {copied ? 'Copié' : 'Copier'}
      </button>
    </div>
  );
}
