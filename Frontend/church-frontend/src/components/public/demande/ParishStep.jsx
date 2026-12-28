import React, { useEffect, useMemo, useState } from 'react';
import Chevron from '../../ui/Chevron';
import AppInput from '../../ui/AppInput';
import LoadState from '../LoadState';
import { useParoissesPublicQuery } from '../../../hooks/queries/usePublicReferentiel';

const VISIBLE = 4;
const plain = (text) => String(text || '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

/** Les paroisses, sous l’intention. La recherche n’apparaît que si la liste est longue. */
export default function ParishStep({ onSelect }) {
  const { data: parishes = [], isLoading, isError, refetch } = useParoissesPublicQuery();
  const [query, setQuery] = useState('');

  const matches = useMemo(() => {
    const words = plain(query).split(/\s+/).filter(Boolean);
    return parishes
      .filter((parish) => {
        const text = plain(`${parish.nom} ${parish.doyenneNom || ''}`);
        return words.every((word) => text.includes(word));
      })
      .sort((a, b) => String(a.nom).localeCompare(String(b.nom), 'fr'));
  }, [parishes, query]);

  // Une seule paroisse : rien à choisir.
  const only = parishes.length === 1 ? parishes[0] : null;
  useEffect(() => { if (only) onSelect(only, { alone: true }); }, [only, onSelect]);

  if (isLoading || isError) {
    return <LoadState loading={isLoading} what="les paroisses" onRetry={refetch} />;
  }

  return (
    <section>
      <h2>Votre paroisse</h2>
      {parishes.length > VISIBLE ? (
        <div className="form-field">
          <label htmlFor="fd-paroisse">Nom ou quartier</label>
          <AppInput
            id="fd-paroisse"
            type="search"
            autoComplete="off"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
          />
        </div>
      ) : null}
      <ul className="line-list step-parishes">
        {matches.slice(0, VISIBLE).map((parish) => (
          <li key={parish.publicId}>
            <button type="button" className="line-link" onClick={() => onSelect(parish)}>
              <span>
                {parish.nom}
                {parish.doyenneNom ? <small>{parish.doyenneNom}</small> : null}
              </span>
              <Chevron />
            </button>
          </li>
        ))}
      </ul>
      <p className="muted" role="status">
        {parishes.length && matches.length === 0 ? 'Aucune paroisse ne porte ce nom sur Missanye.' : null}
        {matches.length > VISIBLE
          ? `Et ${matches.length - VISIBLE} de plus : écrivez un nom pour trouver la vôtre.`
          : null}
      </p>
    </section>
  );
}
