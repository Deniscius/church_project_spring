package com.eyram.dev.church_project_spring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eyram.dev.church_project_spring.business.DTO.request.CelebrationSlotRequest;
import com.eyram.dev.church_project_spring.business.DTO.request.DemandeRequest;
import com.eyram.dev.church_project_spring.business.service.DemandeService;
import com.eyram.dev.church_project_spring.business.service.HoraireService;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Trente messes dans une seule demande : chaque date suit le vrai programme de la paroisse. */
@SpringBootTest(
    properties = {
      "app.admin-seed.enabled=false",
      "app.tenant-catalog.backfill-on-startup=false",
      "saspay.poll-delay-ms=3600000",
      "spring.flyway.repair-on-migrate=false"
    })
@Transactional
@EnabledIfEnvironmentVariable(named = "CI_POSTGRES_SMOKE", matches = "true")
class LongRequestIntegrationTest {
  @Autowired JdbcTemplate jdbc;
  @Autowired DemandeService demands;
  @Autowired HoraireService schedule;

  @Test
  void aThirtyDayRequestFollowsTheProgrammeIncludingASingleMassDay() {
    var offer =
        jdbc.queryForMap(
            """
            SELECT p.id parish, p.public_id parish_id, t.public_id type_id, f.public_id price_id
            FROM forfait_tarif f JOIN type_demande t ON t.id=f.type_demande_id JOIN paroisse p ON p.id=t.paroisse_id
            WHERE f.nombre_celebration=30 AND NOT f.status_del AND NOT t.status_del AND NOT p.is_system
              AND EXISTS (SELECT 1 FROM horaire h WHERE h.paroisse_id=p.id AND NOT h.status_del)
            ORDER BY f.id LIMIT 1
            """);
    UUID parish = (UUID) offer.get("parish_id");
    jdbc.update("UPDATE paroisse SET is_active=true, statut_tenant='ACTIVE' WHERE id=?", offer.get("parish"));
    LocalDate start = LocalDate.now().plusDays(10);
    LocalDate single = start.plusDays(12);
    UUID singleMass = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO horaire(public_id,paroisse_id,jour_semaine,heure_celebration,libelle,is_active,date_specifique,unique_sur_paroisse)
        VALUES (?,?,?,'10:00','Messe unique fictive',true,?,true)
        """,
        singleMass,
        offer.get("parish"),
        List.of("LUNDI", "MARDI", "MERCREDI", "JEUDI", "VENDREDI", "SAMEDI", "DIMANCHE")
            .get(single.getDayOfWeek().ordinal()),
        single);

    List<CelebrationSlotRequest> slots = new ArrayList<>();
    for (int day = 0; day < 30; day++) {
      LocalDate date = start.plusDays(day);
      slots.add(new CelebrationSlotRequest(date, schedule.resolveHorairesForDate(parish, date).get(0).getPublicId(), null));
    }
    assertThat(slots.get(12).horairePublicId()).isEqualTo(singleMass);

    var created = demands.create(request(offer, slots));
    assertThat(
            jdbc.queryForObject(
                """
                SELECT count(*) FROM demande_date dd JOIN demande d ON d.id=dd.demande_id
                WHERE d.public_id=? AND dd.horaire_id IS NOT NULL
                """,
                Long.class,
                created.publicId()))
        .isEqualTo(30);

    // Le compteur de la paroisse n'est pris qu'à l'enregistrement final : les autres dépôts n'attendent pas.
    String changes = "SELECT count(*) FROM desktop_demand_change WHERE demand_public_id=?";
    assertThat(jdbc.queryForObject(changes, Long.class, created.publicId())).isZero();
    jdbc.execute("SET CONSTRAINTS ALL IMMEDIATE");
    assertThat(jdbc.queryForObject(changes, Long.class, created.publicId())).isEqualTo(1);
    jdbc.execute("SET CONSTRAINTS ALL DEFERRED");

    // Un créneau ordinaire le jour de la messe unique reste refusé.
    slots.set(12, new CelebrationSlotRequest(single, slots.get(5).horairePublicId(), null));
    assertThatThrownBy(() -> demands.create(request(offer, slots))).isInstanceOf(BusinessRuleException.class);
  }

  private DemandeRequest request(java.util.Map<String, Object> offer, List<CelebrationSlotRequest> slots) {
    return new DemandeRequest(
        "Action de grâce pour une famille fictive", "Fictif", "Test", "+22890000000", null, null, null,
        slots.get(0).date(), slots.stream().map(CelebrationSlotRequest::date).toList(), slots, true,
        (UUID) offer.get("parish_id"), (UUID) offer.get("type_id"), (UUID) offer.get("price_id"),
        slots.get(0).horairePublicId(), null,
        jdbc.queryForObject("SELECT public_id FROM type_paiement WHERE mode='FLOOZ' AND NOT status_del LIMIT 1", UUID.class));
  }
}
