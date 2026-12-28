import React, { useId } from 'react';

/** Quelques choix, chacun expliqué par une phrase. options : { value, label, hint }. */
export default function ChoiceList({ legend, options, value, onChange, disabled = false }) {
  const name = useId();
  return (
    <fieldset className="choice-list" disabled={disabled}>
      <legend>{legend}</legend>
      {options.map((option) => (
        <label key={option.value}>
          <input type="radio" name={name} checked={option.value === value} onChange={() => onChange(option.value)} />
          <span>{option.label}{option.hint ? <small>{option.hint}</small> : null}</span>
        </label>
      ))}
    </fieldset>
  );
}
