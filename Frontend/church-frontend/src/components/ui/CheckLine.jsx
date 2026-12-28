import React from 'react';

export default function CheckLine({ label, hint, checked, onChange, disabled = false }) {
  return (
    <label className="check-line">
      <input type="checkbox" checked={checked} disabled={disabled} onChange={(event) => onChange(event.target.checked)} />
      <span>{label}{hint ? <small>{hint}</small> : null}</span>
    </label>
  );
}
