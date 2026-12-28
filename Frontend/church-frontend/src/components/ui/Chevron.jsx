import React from 'react';

/** Flèche simple, à droite par défaut. */
export default function Chevron({ back = false }) {
  return (
    <svg className="chevron" width="20" height="20" viewBox="0 0 20 20" fill="none" aria-hidden="true">
      <path
        d={back ? 'M13 3l-7 7 7 7' : 'M7 3l7 7-7 7'}
        stroke="currentColor"
        strokeWidth="2.4"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}
