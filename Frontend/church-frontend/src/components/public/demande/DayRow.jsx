import React from 'react';
import { formatJour, formatPart } from '../../../utils/formatDate';

/** Une ligne du calendrier : le jour à gauche, ses heures à droite. */
export default function DayRow({ iso, price = '', children }) {
  return (
    <li className="day-row">
      <div className="day-date">
        <span>{formatPart(iso, { weekday: 'long' })}</span>
        <strong>
          {Number(iso.slice(8))}
          <small>{formatPart(iso, { month: 'short' })}</small>
        </strong>
        {price ? <small className="day-price">{price}</small> : null}
      </div>
      <div className="day-slots" role="group" aria-label={formatJour(iso)}>{children}</div>
    </li>
  );
}
