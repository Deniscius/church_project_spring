import React from 'react';
import { WEEK_DAY_LABELS } from '../../constants/enums';
import { WEEK, sortDays } from '../../utils/weekDays';

/** Jours de la semaine à cocher. availableDays : seuls jours permis. */
export default function WeekDaySelector({ label, value = [], onChange, availableDays = null }) {
  return (
    <div className="week-day-selector" role="group" aria-label={label}>
      {WEEK.map((day) => (
        <button
          key={day}
          type="button"
          className="week-day-chip"
          aria-pressed={value.includes(day)}
          disabled={Boolean(availableDays) && !availableDays.includes(day)}
          onClick={() => onChange(sortDays(value.includes(day) ? value.filter((item) => item !== day) : [...value, day]))}
        >
          {WEEK_DAY_LABELS[day]}
        </button>
      ))}
    </div>
  );
}
