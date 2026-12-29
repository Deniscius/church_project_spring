import { useMemo } from 'react';
import { useQueries } from '@tanstack/react-query';
import { qk, useTypeDemandesByParishQuery } from './usePublicReferentiel';
import { catalogueQuery } from '../../services/http/catalogue';
import {
  getForfaitDureeLabel,
  isMultiCelebrationForfait,
  NATURE_FORFAIT_LABELS,
} from '../../constants/enums';
import { pickPreferredTypeDemande } from '../../utils/demandePrefill';

const active = (list) => (list || []).filter((item) => item.isActive !== false && !item.statusDel);
const amount = (forfait) => (forfait?.montantForfait != null ? Number(forfait.montantForfait) : null);

/** Ce que la paroisse propose pour un type : une messe, une messe spéciale, une série. */
function formulesOf(type, forfaits) {
  const singles = forfaits.filter((f) => !isMultiCelebrationForfait(f.nombreCelebration));
  const ordinary = singles.filter((f) => f.natureForfait !== 'SPECIALE');
  const special = singles.find((f) => f.natureForfait === 'SPECIALE');
  const series = forfaits.filter((f) => isMultiCelebrationForfait(f.nombreCelebration));
  const formules = [];

  if (ordinary.length) {
    formules.push({ id: `${type.publicId}-messe`, type, forfaits, label: type.libelle, prices: ordinary });
  }
  if (special) {
    formules.push({
      id: `${type.publicId}-speciale`,
      type,
      forfaits,
      speciale: true,
      label: `${type.libelle}, messe spéciale`,
      hint: 'La paroisse accepte d’abord, vous payez ensuite.',
      prices: [special],
    });
  }
  for (const forfait of series) {
    const duree = getForfaitDureeLabel(forfait.nombreCelebration);
    const several = series.some((f) => f !== forfait && f.nombreCelebration === forfait.nombreCelebration);
    const base = type.libelle?.toLowerCase().includes(duree.toLowerCase())
      ? type.libelle
      : `${type.libelle}, ${duree.toLowerCase()}`;
    formules.push({
      id: forfait.publicId,
      type,
      forfaits,
      forfait,
      label: several ? `${base} (${NATURE_FORFAIT_LABELS[forfait.natureForfait] || forfait.nomForfait})` : base,
      hint: `${forfait.nombreCelebration} messes, un jour après l’autre`,
      prices: [forfait],
    });
  }
  return formules;
}

/** Formules demandables dans une paroisse, la plus courante en premier. */
export function useFormules(paroissePublicId) {
  const typesQuery = useTypeDemandesByParishQuery(paroissePublicId);
  const types = typesQuery.data;
  const forfaitQueries = useQueries({
    queries: (types || []).map((type) => ({
      queryKey: qk.forfaitsActifs(type.publicId),
      queryFn: catalogueQuery(`/forfait-tarifs/type-demande/${type.publicId}/actifs`),
      staleTime: 10 * 60_000,
      select: active,
    })),
  });

  const loading = typesQuery.isLoading || forfaitQueries.some((query) => query.isLoading);
  const failed = typesQuery.isError || (forfaitQueries.length > 0 && forfaitQueries.every((q) => q.isError));
  const stamp = forfaitQueries.map((query) => query.dataUpdatedAt).join('|');

  const formules = useMemo(() => {
    if (loading || !types?.length) return [];
    const preferred = pickPreferredTypeDemande(types);
    return types
      .flatMap((type, index) => formulesOf(type, forfaitQueries[index]?.data || []))
      .sort((a, b) => Number(b.type === preferred) - Number(a.type === preferred));
    // Les données des requêtes changent avec leur horodatage.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [types, loading, stamp]);

  const refetch = () => {
    typesQuery.refetch();
    forfaitQueries.forEach((query) => query.isError && query.refetch());
  };

  return { formules, loading, failed, refetch };
}

/** « 2 000 F CFA », ou « 2 000 F CFA, 5 000 F CFA le dimanche ». */
export function priceLabel(formule, format) {
  const prices = formule?.prices || [];
  const normale = prices.find((f) => f.natureForfait !== 'DOMINICALE');
  const dominicale = prices.find((f) => f.natureForfait === 'DOMINICALE');
  const first = amount(normale);
  const sunday = amount(dominicale);
  if (first == null && sunday == null) return '';
  if (first == null) return format(sunday);
  if (sunday == null || sunday === first) return format(first);
  return `${format(first)}, ${format(sunday)} le dimanche`;
}
