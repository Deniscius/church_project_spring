package com.eyram.dev.church_project_spring.business.service.impl;

import com.eyram.dev.church_project_spring.business.entities.Horaire;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Retient, le temps d'un seul dépôt, les horaires et le programme déjà lus : les contrôles d'une demande
 * les consultent plusieurs fois, jusqu'à une centaine pour une trentaine. À ouvrir uniquement autour d'un
 * traitement qui ne modifie aucun horaire.
 */
final class LecturesDepot implements AutoCloseable {
    record Programme(Paroisse paroisse, List<Horaire> semaine, List<Horaire> dates, LocalDate debut, LocalDate fin) {
        boolean couvre(LocalDate date) {
            return !date.isBefore(debut) && !date.isAfter(fin);
        }
    }

    private static final ThreadLocal<LecturesDepot> EN_COURS = new ThreadLocal<>();

    final Map<UUID, Programme> programmes = new HashMap<>();
    final Map<UUID, Horaire> horaires = new HashMap<>();

    static LecturesDepot ouvrir() {
        LecturesDepot lectures = new LecturesDepot();
        EN_COURS.set(lectures);
        return lectures;
    }

    /** Nul en dehors d'un dépôt : chaque lecture retourne alors en base. */
    static LecturesDepot enCours() {
        return EN_COURS.get();
    }

    @Override
    public void close() {
        EN_COURS.remove();
    }
}
