import React, { useEffect, useMemo, useState } from 'react';
import LoadState from '../LoadState';
import MassDays from './MassDays';
import SeriesDays from './SeriesDays';
import { usePublicDemandeDraft } from '../../../contexts/publicDemandeDraft.context';
import { useHorairesByParishQuery } from '../../../hooks/queries/usePublicReferentiel';
import { priceLabel, useFormules } from '../../../hooks/queries/useFormules';
import { usePricesWithFees } from '../../../hooks/queries/usePaymentFees';
import { formatCurrency } from '../../../utils/formatCurrency';
import { getUserTimeZone, PARISH_TIME_ZONE } from '../../../utils/formatTime';
import { isMultiCelebrationForfait } from '../../../constants/enums';
import {
  celebrationFields,
  forfaitFields,
  NO_CELEBRATION,
  slotsForDate,
  typeFields,
} from '../../../utils/celebrationSlots';

/** La formule du brouillon, ou la première proposée. */
function currentFormule(formules, draft) {
  const ofType = formules.filter((f) => f.type.publicId === draft.typeDemandePublicId);
  return ofType.find((f) => f.forfait && f.forfait.publicId === draft.forfaitTarifPublicId)
    || ofType.find((f) => !f.forfait && Boolean(f.speciale) === Boolean(draft.demandeSpeciale))
    || ofType[0]
    || null;
}

function FormuleList({ formules, current, price, onSelect }) {
  return (
    <fieldset className="choice-list">
      <legend className="step-subtitle">Quelle demande ?</legend>
      {formules.map((formule) => (
        <label key={formule.id} className="choice">
          <input
            type="radio"
            name="formule"
            checked={formule.id === current?.id}
            onChange={() => onSelect(formule)}
          />
          <span>
            {formule.label}
            <small>{[priceLabel(formule, price), formule.hint].filter(Boolean).join('. ')}</small>
          </span>
        </label>
      ))}
    </fieldset>
  );
}

/**
 * Sans onChangeParish, la paroisse est fixée d’avance (saisie au secrétariat).
 * quick : les prochaines messes d’abord, le calendrier sur demande.
 */
export default function DayStep({ onChangeParish, quick = false }) {
  const { draft, patch } = usePublicDemandeDraft();
  const horairesQuery = useHorairesByParishQuery(draft.paroissePublicId);
  const { formules, loading, failed, refetch } = useFormules(draft.paroissePublicId);
  const [choosing, setChoosing] = useState(false);

  const horaires = horairesQuery.data;
  const formule = useMemo(() => currentFormule(formules, draft), [formules, draft]);
  const ready = !loading && !horairesQuery.isLoading && Boolean(horaires);

  // En ligne, chaque prix annoncé comprend les frais ; au secrétariat, les espèces n’en ont pas.
  const priced = !quick || !formule ? [] : [
    ...formule.forfaits.filter((forfait) => !isMultiCelebrationForfait(forfait.nombreCelebration)),
    ...(choosing ? formules : [formule]).flatMap((item) => item.prices),
  ];
  const { pending, withFees, format } = usePricesWithFees(priced.map((forfait) => forfait.montantForfait));
  const price = quick ? format : formatCurrency;

  const selectFormule = (next) => {
    patch({
      ...NO_CELEBRATION,
      ...typeFields(next.type),
      ...forfaitFields(next.forfait || null),
      demandeSpeciale: Boolean(next.speciale),
    });
    setChoosing(false);
  };

  // Garde la messe déjà choisie (page Horaires, retour en arrière) si elle est
  // toujours possible, avec son tarif ; sinon elle est retirée et on le dit.
  useEffect(() => {
    if (!ready || !formules.length) return;
    if (!formule) {
      const special = draft.prefillNatureHonoraire === 'SPECIALE';
      const next = (special && formules.find((f) => f.speciale)) || formules[0];
      patch({
        ...typeFields(next.type),
        ...(next.forfait ? { ...NO_CELEBRATION, ...forfaitFields(next.forfait) } : {}),
        demandeSpeciale: Boolean(next.speciale),
      });
      return;
    }
    if (formule.forfait || !draft.dateDebut || draft.heurePersonnalisee) return;
    const match = slotsForDate({
      iso: draft.dateDebut,
      horaires,
      forfaits: formule.forfaits,
      type: formule.type,
      speciale: formule.speciale,
    }).find(({ slot }) => slot.publicId === draft.horairePublicId);
    if (!match) {
      patch({ ...NO_CELEBRATION, ...forfaitFields(null), messeRetiree: true });
    } else if (match.forfait.publicId !== draft.forfaitTarifPublicId || draft.prefillFromSchedule) {
      patch(celebrationFields({ iso: draft.dateDebut, ...match }));
    }
  }, [ready, formules, formule, horaires, draft, patch]);

  return (
    <>
      {onChangeParish ? (
        <section>
          <h2>Votre paroisse</h2>
          <p className="choice-line">
            <span>{draft.paroisseNom}</span>
            <button type="button" className="text-button" onClick={onChangeParish} aria-label="Changer de paroisse">
              Changer
            </button>
          </p>
        </section>
      ) : null}

      {!ready || !formules.length ? (
        <>
          {!ready || failed || horairesQuery.isError ? (
            <LoadState
              loading={(loading || horairesQuery.isLoading) && !failed && !horairesQuery.isError}
              what="les messes de cette paroisse"
              onRetry={() => { refetch(); horairesQuery.refetch(); }}
            />
          ) : (
            <p>
              {onChangeParish
                ? 'Cette paroisse ne prend pas encore de demandes en ligne. Adressez-vous à son secrétariat.'
                : 'Aucun tarif n’est encore enregistré pour votre paroisse. Ajoutez-en un dans « Forfaits ».'}
            </p>
          )}
        </>
      ) : null}

      {ready && formule ? (
        <section className="step-day">
          <h2>{formule.forfait ? 'À partir de quel jour ?' : quick ? 'Quelle messe ?' : 'Quel jour ?'}</h2>
          {quick ? (
            <p className="muted day-note">
              {withFees || pending ? 'Frais de paiement compris.' : 'Les frais de paiement s’ajoutent à ces prix.'}
            </p>
          ) : null}
          {choosing ? (
            <FormuleList formules={formules} current={formule} price={price} onSelect={selectFormule} />
          ) : null}
          {!choosing && formule !== formules[0] ? (
            <p className="choice-line">
              <span>
                {formule.label}
                <small>{priceLabel(formule, price)}</small>
              </span>
              <button type="button" className="text-button" onClick={() => setChoosing(true)} aria-label="Changer de demande">
                Changer
              </button>
            </p>
          ) : null}

          {draft.messeRetiree ? (
            <p className="notice" role="status">
              La messe choisie n’est plus possible : il faut demander au moins{' '}
              {formule.type.delaiMinimumHeures ?? 24} heures avant. Choisissez-en une autre.
            </p>
          ) : null}
          {getUserTimeZone() !== PARISH_TIME_ZONE ? (
            <p className="muted">Les heures sont celles de Lomé.</p>
          ) : null}

          {choosing ? null : formule.forfait ? (
            <SeriesDays key={formule.id} formule={formule} horaires={horaires} />
          ) : (
            <MassDays key={formule.id} formule={formule} horaires={horaires} quick={quick} price={price} />
          )}

          {!choosing && formules.length > 1 && formule === formules[0] ? (
            <button
              type="button"
              className="text-button"
              onClick={() => { setChoosing(true); document.querySelector('.step-day')?.scrollIntoView(); }}
            >
              Autre demande : neuvaine, messe spéciale…
            </button>
          ) : null}
        </section>
      ) : null}
    </>
  );
}
