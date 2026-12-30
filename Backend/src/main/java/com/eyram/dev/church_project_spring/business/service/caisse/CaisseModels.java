package com.eyram.dev.church_project_spring.business.service.caisse;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Échanges de l'écran « Espèces au secrétariat ». */
public final class CaisseModels {
    private CaisseModels() {}

    public enum Statut { REMISE, RECUE, RENVOYEE }

    /**
     * Espèces reçues par une personne et pas encore remises.
     * {@code aCloturer} : le compte connecté peut la clôturer (la sienne, ou celle d'une personne partie).
     */
    public record CaisseOuverte(UUID secretaireId, String nom, int nombre, long attendu,
                                LocalDateTime premier, LocalDateTime dernier, boolean aMoi, boolean partie, boolean aCloturer) {}

    public record Cloture(UUID publicId, UUID secretaireId, String secretaire, String cloturePar, LocalDateTime clotureLe,
                          LocalDateTime premier, LocalDateTime dernier, int nombre, long attendu, long compte, long ecart,
                          String motifEcart, Statut statut, String traitePar, LocalDateTime traiteLe, String motifRenvoi) {}

    public record Page(List<CaisseOuverte> ouvertes, List<Cloture> aRecevoir, List<Cloture> historique,
                       long totalHistorique, int page, int size) {}

    /** {@code attendu} : total affiché au moment du comptage ; il protège d'un encaissement arrivé entre-temps. */
    public record Comptage(@NotNull UUID secretaireId, @NotNull @Positive Long attendu,
                           @NotNull @PositiveOrZero @Max(1_000_000_000_000L) Long compte, @Size(max = 250) String motif) {}

    public record Motif(@NotBlank(message = "Écrivez la raison.") @Size(max = 250) String motif) {}
}
