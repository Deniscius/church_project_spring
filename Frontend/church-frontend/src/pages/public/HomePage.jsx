import React, { useMemo } from 'react';
import { Link } from 'react-router-dom';
import ChurchArt from '../../components/public/ChurchArt';
import Chevron from '../../components/ui/Chevron';
import { useHorairesPublicActivesQuery } from '../../hooks/queries/usePublicReferentiel';
import { compareTimeAsc, formatHeure } from '../../utils/formatTime';
import { formatJour } from '../../utils/formatDate';
import { parishUpcomingWeek } from '../../utils/parishCalendar';
import { isCelebrationSlotAvailable } from '../../utils/schedulingUtils';
import { parishSlots } from '../../utils/parishSlots';

/** Première messe annoncée, toutes paroisses confondues. */
function nextMass(parishes) {
  const week = parishUpcomingWeek();
  for (const [index, day] of week.entries()) {
    const [first] = (parishes || [])
      .flatMap((parish) => parishSlots(parish, day)
        .filter((slot) => isCelebrationSlotAvailable(day.iso, slot.heureCelebration))
        .map((slot) => ({ heure: slot.heureCelebration, paroisse: parish.paroisseNom })))
      .sort((a, b) => compareTimeAsc(a.heure, b.heure));
    if (first) {
      const quand = index === 0 ? 'aujourd’hui' : index === 1 ? 'demain' : formatJour(day.iso);
      return { ...first, quand };
    }
  }
  return null;
}

export default function HomePage() {
  const { data } = useHorairesPublicActivesQuery();
  const mass = useMemo(() => nextMass(Array.isArray(data) ? data : []), [data]);

  return (
    <div className="home">
      <section className="home-top">
        <div className="site-width home-grid">
          <div className="home-title">
            <h1>Demandez une messe dans votre paroisse</h1>
            <p className="home-lead">
              Écrivez votre intention, choisissez le jour, payez en ligne.
            </p>
          </div>
          <div className="home-action">
            <Link className="btn btn-primary" to="/demande">Faire une demande</Link>
            <p>Sans créer de compte</p>
          </div>
        </div>
        {/* Le dessin est fait pour un fond clair ; en thème sombre, l’église seule le remplace. */}
        <img className="home-scene" src="/assets/accueil.webp" alt="" width="1086" height="612" />
        <ChurchArt className="home-church" />
      </section>

      <div className="site-width home-under">
        {mass ? (
          <p className="home-next">
            <span>
              Prochaine messe {mass.quand}, <strong>{formatHeure(mass.heure)}</strong>, {mass.paroisse}
            </span>
            <Link to="/horaires">Voir tous les horaires</Link>
          </p>
        ) : null}
        <nav className="home-links" aria-label="Autres pages">
          <Link className="line-link" to="/suivi">Retrouver ma demande<Chevron /></Link>
          <Link className="line-link" to="/horaires">Horaires des messes<Chevron /></Link>
          <Link className="line-link" to="/admin/login">Espace paroisse<Chevron /></Link>
        </nav>
      </div>
    </div>
  );
}
