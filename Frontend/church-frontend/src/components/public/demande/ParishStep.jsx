import React, { useMemo, useState } from 'react';
import Chevron from '../../ui/Chevron';
import AppInput from '../../ui/AppInput';
import LoadState from '../LoadState';
import { useParoissesPublicQuery } from '../../../hooks/queries/usePublicReferentiel';

const VISIBLE = 12;
const plain = (text) => String(text || '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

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

  if (isLoading || isError) {
    return <LoadState loading={isLoading} what="les paroisses" onRetry={refetch} />;
  }

  return (
    <>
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
        {matches.length === 0 ? 'Aucune paroisse ne porte ce nom sur Missanye.' : null}
        {matches.length > VISIBLE
          ? `${matches.length - VISIBLE} autres paroisses : écrivez un nom pour les trouver.`
          : null}
      </p>
    </>
  );
}
