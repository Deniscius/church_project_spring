import React from 'react';
import { badgeLabel, getBadgeClass } from '../../utils/statusMapper';

export default function AppBadge({ value, label }) {
  return <span className={getBadgeClass(value)}>{label || badgeLabel(value)}</span>;
}
