/* eslint-disable react-refresh/only-export-components */
import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useReducer,
} from 'react';
import { toE164, DEFAULT_PHONE_COUNTRY_ISO, parseStoredPhone } from '../utils/phone';
import { isOnlineMode } from '../constants/paymentModes';
import { DRAFT_STORAGE_KEY } from '../utils/demandePrefill';
import { forfaitFields, NO_CELEBRATION, typeFields } from '../utils/celebrationSlots';

const initialDraft = {
  intention: '',
  prenomFidele: '',
  nomFidele: '',
  telFidele: '',
  /** ISO pays pour l'indicatif (ex. TG) — le national est saisi à part. */
  telCountryIso: DEFAULT_PHONE_COUNTRY_ISO,
  telNational: '',
  emailFidele: '',
  nomCoursier: '',
  paroissePublicId: '',
  paroisseNom: '',
  typeDemandePublicId: '',
  typeDemandeLibelle: '',
  typeDemandeDelaiMinimumHeures: 24,
  typeDemandeJoursCelebrationAutorises: [],
  forfaitTarifPublicId: '',
  forfaitLabel: '',
  forfaitNature: '',
  forfaitHeurePersonnalise: false,
  forfaitNombreCelebration: null,
  forfaitNombreJour: null,
  forfaitMontant: null,
  forfaitJoursCelebrationAutorises: [],
  horairePublicId: '',
  horaireLibelle: '',
  horaireHeureCelebration: '',
  horaireJourSemaine: '',
  heurePersonnalisee: '',
  dateDebut: '',
  datesCelebration: [],
  /** Multi : { [isoDate]: { horairePublicId, horaireLibelle, heureCelebration, jourSemaine, heurePersonnalisee } } */
  dateSchedules: {},
  typePaiementPublicId: '',
  typePaiementLibelle: '',
  typePaiementMode: '',
  /** Messe spéciale demandée : la paroisse accepte avant le paiement. */
  demandeSpeciale: false,
  /** true si brouillon issu d'un créneau accueil / horaires */
  prefillFromSchedule: false,
  /** Nature d'honoraire du créneau (NORMALE / DOMINICALE / SPECIALE) */
  prefillNatureHonoraire: '',
};

function loadDraftFromStorage(persist) {
  try {
    const raw = persist ? sessionStorage.getItem(DRAFT_STORAGE_KEY) : null;
    if (!raw) return { ...initialDraft };
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object') return { ...initialDraft };
    const merged = {
      ...initialDraft,
      ...parsed,
      datesCelebration: Array.isArray(parsed.datesCelebration) ? parsed.datesCelebration : [],
      dateSchedules:
        parsed.dateSchedules && typeof parsed.dateSchedules === 'object'
          ? parsed.dateSchedules
          : {},
    };
    // Brouillon d’avant : seuls les moyens de paiement en ligne restent proposés.
    if (!isOnlineMode(merged.typePaiementMode)) {
      merged.typePaiementPublicId = '';
      merged.typePaiementMode = '';
    }
    if (merged.telNational) {
      const iso = merged.telCountryIso || DEFAULT_PHONE_COUNTRY_ISO;
      merged.telCountryIso = iso;
      merged.telFidele = toE164(iso, merged.telNational) || merged.telFidele || '';
    } else if (merged.telFidele) {
      const parsedPhone = parseStoredPhone(
        merged.telFidele,
        merged.telCountryIso || DEFAULT_PHONE_COUNTRY_ISO
      );
      merged.telCountryIso = parsedPhone.iso;
      merged.telNational = parsedPhone.national;
      merged.telFidele = toE164(parsedPhone.iso, parsedPhone.national) || merged.telFidele;
    }
    return merged;
  } catch {
    return { ...initialDraft };
  }
}

function draftReducer(state, action) {
  switch (action.type) {
    case 'PATCH':
      return { ...state, ...action.payload };
    case 'SELECT_PAROISSE': {
      const { publicId, nom } = action.payload;
      if (publicId && publicId === state.paroissePublicId) {
        return { ...state, paroisseNom: nom || state.paroisseNom || '' };
      }
      // Autre paroisse : ses messes et ses tarifs sont différents, on repart de zéro.
      return {
        ...state,
        ...NO_CELEBRATION,
        ...typeFields(null),
        ...forfaitFields(null),
        demandeSpeciale: false,
        paroissePublicId: publicId,
        paroisseNom: nom || '',
      };
    }
    case 'SELECT_PAIEMENT': {
      const { publicId, libelle, mode } = action.payload;
      return {
        ...state,
        typePaiementPublicId: publicId,
        typePaiementLibelle: libelle || '',
        typePaiementMode: mode || '',
      };
    }
    case 'RESET':
      return { ...initialDraft };
    default:
      return state;
  }
}

export const PublicDemandeDraftContext = createContext(null);

/** persist={false} : au secrétariat, rien ne reste sur l’ordinateur d’une personne à l’autre. */
export function PublicDemandeDraftProvider({ children, persist = true }) {
  const [draft, dispatch] = useReducer(draftReducer, persist, loadDraftFromStorage);

  useEffect(() => {
    if (!persist) return undefined;
    const timer = window.setTimeout(() => {
      try {
        sessionStorage.setItem(DRAFT_STORAGE_KEY, JSON.stringify(draft));
      } catch {
        /* quota */
      }
    }, 400);
    return () => window.clearTimeout(timer);
  }, [draft, persist]);

  const patch = useCallback((payload) => {
    dispatch({ type: 'PATCH', payload });
  }, []);

  const reset = useCallback(() => {
    try {
      if (persist) sessionStorage.removeItem(DRAFT_STORAGE_KEY);
      sessionStorage.removeItem('public_demande_draft_v1');
    } catch {
      /* */
    }
    dispatch({ type: 'RESET' });
  }, [persist]);

  const value = useMemo(
    () => ({
      draft,
      dispatch,
      patch,
      reset,
    }),
    [draft, patch, reset]
  );

  return (
    <PublicDemandeDraftContext.Provider value={value}>
      {children}
    </PublicDemandeDraftContext.Provider>
  );
}

export function usePublicDemandeDraft() {
  const ctx = useContext(PublicDemandeDraftContext);
  if (!ctx) {
    throw new Error('usePublicDemandeDraft doit être utilisé dans PublicDemandeDraftProvider');
  }
  return ctx;
}
