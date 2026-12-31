import React from 'react';

const SHAPES = {
  ok: <><circle cx="10" cy="10" r="9" fill="var(--success)" /><path d="M5.8 10.4l2.8 2.8 5.6-6" stroke="var(--surface)" strokeWidth="2.2" fill="none" strokeLinecap="round" strokeLinejoin="round" /></>,
  wait: <><circle cx="10" cy="10" r="8" fill="none" stroke="var(--field)" strokeWidth="2" /><path d="M10 5.6V10l3 2" stroke="var(--field)" strokeWidth="2" fill="none" strokeLinecap="round" /></>,
  no: <><circle cx="10" cy="10" r="9" fill="var(--warning)" /><path d="M6.8 6.8l6.4 6.4M13.2 6.8l-6.4 6.4" stroke="var(--surface)" strokeWidth="2.2" strokeLinecap="round" /></>,
  none: <circle cx="10" cy="10" r="8" fill="none" stroke="var(--warning)" strokeWidth="2" strokeDasharray="3.4 2.9" />,
};

/** Repère de lecture rapide ; le mot écrit à côté dit toujours la même chose. */
export default function AnswerMark({ state }) {
  return <svg className="answer-mark" width="20" height="20" viewBox="0 0 20 20" aria-hidden="true">{SHAPES[state] || SHAPES.wait}</svg>;
}
