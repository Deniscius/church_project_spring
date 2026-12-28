import React from 'react';

/** Choix d’une liste parmi quelques-unes. value : null si aucune n’est active. */
export default function ViewTabs({ label, options, value, onChange }) {
  return (
    <div className="view-tabs" role="group" aria-label={label}>
      {options.map((option) => (
        <button
          key={option.value}
          type="button"
          aria-pressed={option.value === value}
          onClick={() => onChange(option.value)}
        >
          {option.label}{option.count ? <b>{option.count}</b> : null}
        </button>
      ))}
    </div>
  );
}
