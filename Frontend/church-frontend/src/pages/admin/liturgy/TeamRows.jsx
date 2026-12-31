import React from 'react';
import { Link } from 'react-router-dom';
import AnswerMark from '../../../components/ui/AnswerMark';
import Chevron from '../../../components/ui/Chevron';
import { formatJour, majuscule } from '../../../utils/formatDate';
import { formatHeure } from '../../../utils/formatTime';
import { answerLabel, KINDS, pointsLabel, teamLines } from '../../../utils/liturgy';

const COLUMNS = [
  { label: 'Célébrant', codes: ['CELEBRANT', 'CONCELEBRANT'] },
  { label: 'Lecteurs', codes: ['FIRST_READING', 'SECOND_READING'] },
  { label: 'Psaume', codes: ['PSALM'] },
  { label: 'Chorale', codes: ['CHOIR'] },
  { label: 'Servants', codes: ['SERVERS'] },
  { label: 'Fidei custos', codes: ['FIDEI_CUSTOS'] },
];
const known = COLUMNS.flatMap((column) => column.codes);
const ALL = [...COLUMNS, { label: 'Autres', other: true }];
const linesOf = (column, lines) => lines.filter((line) => (column.other ? !known.includes(line.role.code) : column.codes.includes(line.role.code)));

/** Ce qui demande une action passe devant : indisponible, personne, sans réponse. */
const WORST = ['no', 'none', 'wait', 'choir', 'ok'];

function Cell({ column, lines }) {
  if (!lines.length) return <span className="mass-cell mass-cell--empty" aria-hidden="true" />;
  const [worst] = [...lines].sort((a, b) => b.due - a.due || WORST.indexOf(a.state) - WORST.indexOf(b.state));
  const same = lines.filter((line) => line.state === worst.state && line.due === worst.due);
  const names = (list) => list.map((line) => line.person?.name || 'Personne retirée').join(', ');
  const people = lines.filter((line) => line.item);
  let name;
  let detail = answerLabel(worst);
  if (worst.state === 'choir') { name = 'Chanté'; detail = 'Par la chorale'; }
  else if (worst.state === 'none') {
    name = people.length ? names(people) : 'À désigner';
    detail = people.length || column.other ? `${same.map((line) => line.role.label).join(', ')} à confier` : '';
  } else {
    name = names(worst.due ? same : people);
    if (worst.state === 'ok' && people.length > 1) detail = 'Ont confirmé';
  }
  return (
    <span className={`mass-cell${worst.due ? ' due' : ''}`}>
      <AnswerMark state={worst.state === 'choir' ? 'wait' : worst.state} />
      <span><b className="mass-role">{column.label}</b><strong>{name}</strong>{detail ? <small>{detail}</small> : null}</span>
    </span>
  );
}

/** Sur téléphone, seuls les points à régler sont détaillés. */
function restText(lines) {
  const count = (state) => new Set(lines.filter((line) => !line.due && line.state === state).map((line) => line.item?.participantId)).size;
  const [ok, wait] = [count('ok'), count('wait')];
  return [
    ok ? `${ok} ${ok > 1 ? 'ont confirmé' : 'a confirmé'}` : '',
    wait ? `${wait} ${wait > 1 ? 'réponses attendues' : 'réponse attendue'}` : '',
  ].filter(Boolean).join(', ');
}

/** Les messes, jour par jour : une ligne par messe, une colonne par service. */
export default function TeamRows({ events, data }) {
  const rows = events.map((event) => ({ event, lines: teamLines(event, data) }));
  const columns = ALL.filter((column) => rows.some((row) => linesOf(column, row.lines).length));
  const days = new Map();
  for (const row of rows) {
    const iso = row.event.startsAt.slice(0, 10);
    days.set(iso, [...(days.get(iso) || []), row]);
  }
  return (
    <div className="masses" style={{ '--columns': columns.length || 1 }}>
      <div className="mass-head" aria-hidden="true"><span>Heure</span>{columns.map((column) => <span key={column.label}>{column.label}</span>)}</div>
      {[...days].map(([iso, items]) => {
        const points = items.reduce((sum, row) => sum + row.lines.filter((line) => line.due).length, 0);
        return (
          <section key={iso} aria-labelledby={`regler-${iso}`}>
            <div className="section-head"><h2 id={`regler-${iso}`}>{majuscule(formatJour(iso))}</h2>{points ? <span className="due">{pointsLabel(points)}</span> : null}</div>
            <ul>
              {items.map(({ event, lines }) => {
                const due = lines.some((line) => line.due);
                const rest = restText(lines);
                return (
                  <li key={event.id}>
                    <Link className={`mass${due ? ' mass--due' : ''}`} to={`/admin/liturgie/${iso}/${event.id}`}>
                      <span className="mass-time">{formatHeure(event.startsAt.slice(11, 16))}{event.kind === 'MASS' && !event.special ? null : <small>{event.kind === 'MASS' ? event.title : KINDS[event.kind]}</small>}</span>
                      {columns.map((column) => <Cell key={column.label} column={column} lines={linesOf(column, lines)} />)}
                      <span className="mass-rest">{due ? rest : 'Équipe prête, à valider'}</span>
                      <Chevron />
                    </Link>
                  </li>
                );
              })}
            </ul>
          </section>
        );
      })}
      <ul className="mass-key" aria-label="Légende">
        <li><AnswerMark state="ok" />A confirmé</li>
        <li><AnswerMark state="wait" />Pas encore de réponse</li>
        <li><AnswerMark state="no" />Indisponible</li>
        <li><AnswerMark state="none" />Personne n’est désigné</li>
      </ul>
    </div>
  );
}
