import React from 'react';
import Chevron from './Chevron';

/** Ligne de liste qui ouvre un détail sur place. */
export default function RowButton({ onClick, className = '', children, ...rest }) {
  return <li><button type="button" className={`row-link ${className}`.trim()} onClick={onClick} {...rest}>{children}<Chevron /></button></li>;
}
