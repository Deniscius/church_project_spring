package com.eyram.dev.church_project_spring.business.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.eyram.dev.church_project_spring.business.entities.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class DemandeNotifierTest {
    private static Demande demande(String prenom, String nom, String coursier, String paroisse) {
        var parish = new Paroisse();
        parish.setNom(paroisse);
        var demande = new Demande();
        demande.setParoisse(parish);
        demande.setPrenomFidele(prenom);
        demande.setNomFidele(nom);
        demande.setNomCoursier(coursier);
        demande.setIntention("Repos de l'âme de Yao");
        demande.setCodeSuivie("MS-SPA-7K4P92XDQ3");
        return demande;
    }

    private static DemandeDate mass() {
        var date = new DemandeDate();
        date.setDateCelebration(LocalDate.of(2027, 1, 10));
        date.setHeurePersonnalisee(LocalTime.of(6, 30));
        return date;
    }

    @Test
    void theSmsNamesWhoAskedAndForWhom() {
        assertThat(DemandeNotifier.paidText(demande("Afi", "Mensah", "Kossi Mensah", "Paroisse Saint Pierre"), List.of(mass()), 2193))
                .isEqualTo("Missanye: 2193 F bien payés. Demande de messe faite par Kossi Mensah au nom d'Afi Mensah:"
                        + " Saint Pierre, le 10/01 à 6h30. Code MS-SPA-7K4P92XDQ3");
    }

    @Test
    void withoutANameNothingIsInvented() {
        assertThat(DemandeNotifier.paidText(demande(null, "Un(e) chrétien(ne)", null, "Saint Pierre"), List.of(mass(), mass(), mass()), 6500))
                .isEqualTo("Missanye: 6500 F bien payés. Demande de messe: Saint Pierre, 3 messes dès le 10/01 à 6h30."
                        + " Code MS-SPA-7K4P92XDQ3");
    }

    @Test
    void itAlwaysFitsInOneSmsKeepsTheCodeAndNeverTellsTheIntention() {
        String longName = "Marie-Madeleine Essivi Akouvi Améyo Adjoa Kpodzro-Agbétossou";
        for (var demande : List.of(
                demande("Afi", "Mensah", longName, "Paroisse Saint Pierre"),
                demande(longName, longName, longName, "Paroisse Notre-Dame du Sacré-Cœur de Jésus et de Tous les Saints de Lomé"))) {
            String text = DemandeNotifier.paidText(demande, List.of(mass(), mass()), 1234567);
            assertThat(text.length()).isLessThanOrEqualTo(160);
            assertThat(text).contains("MS-SPA-7K4P92XDQ3", "1234567 F").doesNotContain("Yao");
        }
    }
}
