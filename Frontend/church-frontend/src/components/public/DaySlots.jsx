import React from 'react';
import { useNavigate } from 'react-router-dom';
import { respectsDelay } from '../../utils/celebrationSlots';
import { seedDemandeDraftFromSchedule } from '../../utils/demandePrefill';
import { formatHeure, formatTime } from '../../utils/formatTime';

/** Heures de messe d’une paroisse un jour donné : toucher une heure commence la demande. */
export default function DaySlots({ parish, day }) {
  const navigate = useNavigate();
  const open = (slot) => respectsDelay(day.iso, slot.heureCelebration, 24);
  const ask = (slot) => {
    seedDemandeDraftFromSchedule({
      paroissePublicId: parish.paroissePublicId,
      paroisseNom: parish.paroisseNom,
      horairePublicId: slot?.publicId,
      horaireLibelle: slot?.libelle || '',
      heureCelebration: slot ? formatTime(slot.heureCelebration) : '',
      jourSemaine: slot ? slot.jourSemaine || day.day : '',
      dateIso: slot ? day.iso : '',
      natureHonoraire: slot?.natureHonoraire || '',
    });
    navigate('/demande');
  };
  return (
    <div className="day-slots">
      {parish.slots.map((slot) => {
        const label = formatHeure(slot.heureCelebration);
        return open(slot) ? (
          <button
            key={slot.publicId}
            type="button"
            className="slot"
            title={slot.libelle || undefined}
            aria-label={`Demander la messe de ${label}, ${parish.paroisseNom}`}
            onClick={() => ask(slot)}
          >
            {label}
          </button>
        ) : (
          <span key={slot.publicId} className="slot slot--past" title={slot.libelle || undefined}>{label}</span>
        );
      })}
      {parish.slots.every(open) ? null : (
        <button type="button" className="text-button" onClick={() => ask()}>Demander un autre jour</button>
      )}
    </div>
  );
}
