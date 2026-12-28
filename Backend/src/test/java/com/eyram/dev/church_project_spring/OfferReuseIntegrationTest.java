package com.eyram.dev.church_project_spring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Un tarif supprimé libère son nom et son code ; deux tarifs actifs ne les partagent jamais. */
@SpringBootTest(
    properties = {
      "app.admin-seed.enabled=false",
      "app.tenant-catalog.backfill-on-startup=false",
      "saspay.poll-delay-ms=3600000",
      "spring.flyway.repair-on-migrate=false"
    })
@Transactional
@EnabledIfEnvironmentVariable(named = "CI_POSTGRES_SMOKE", matches = "true")
class OfferReuseIntegrationTest {
  @Autowired JdbcTemplate jdbc;
  long parish;

  @BeforeEach
  void prepare() {
    parish = jdbc.queryForObject("SELECT id FROM paroisse ORDER BY id LIMIT 1", Long.class);
  }

  private long type() {
    return jdbc.queryForObject(
        """
        INSERT INTO type_demande(public_id,paroisse_id,type_principal,libelle)
        VALUES (?,?,'EUCHARISTIE','Demande fictive') RETURNING id
        """,
        Long.class, UUID.randomUUID(), parish);
  }

  private void tariff(long type) {
    jdbc.update(
        """
        INSERT INTO forfait_tarif(public_id,type_demande_id,paroisse_id,code_forfait,nom_forfait,nature_forfait,montant_forfait)
        VALUES (?,?,?,'FICTIF-1','Messe fictive','NORMALE',2000)
        """,
        UUID.randomUUID(), type, parish);
  }

  @Test
  void deletedOfferCanBeCreatedAgainWithTheSameName() {
    long type = type();
    tariff(type);
    jdbc.update("UPDATE forfait_tarif SET status_del=true WHERE type_demande_id=?", type);
    tariff(type);
    jdbc.update("UPDATE type_demande SET status_del=true WHERE id=?", type);
    assertThat(type()).isNotEqualTo(type);
  }

  @Test
  void twoActiveOffersCannotShareTheirName() {
    type();
    assertThatThrownBy(this::type).isInstanceOf(DuplicateKeyException.class);
  }
}
