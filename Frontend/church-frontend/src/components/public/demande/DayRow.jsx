import React from 'react';
import { formatJour, formatPart } from '../../../utils/formatDate';

/** Une ligne du calendrier : le jour à gauche, ses heures à droite. */
export default function DayRow({ iso, children }) {
  return (
    <li className="day-row">
      <div className="day-date">
        <span>{formatPart(iso, { weekday: 'long' })}</span>
        <strong>
          {Number(iso.slice(8))}
          <small>{formatPart(iso, { month: 'short' })}</small>
        </strong>
      </div>
      <div className="day-slots" role="group" aria-label={formatJour(iso)}>{children}</div>
    </li>
  );
}
