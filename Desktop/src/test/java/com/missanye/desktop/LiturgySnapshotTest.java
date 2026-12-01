package com.missanye.desktop;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.missanye.desktop.admin.LiturgySnapshot;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LiturgySnapshotTest {
    @Test void mapsMonthlyTeamAndKeepsPrivateFieldsOutOfCache() throws Exception {
        var snapshot=new ObjectMapper().readTree("""
          {"participants":[{"id":"p","name":"Prêtre test","telephone":"private"}],
          "roles":[{"code":"CELEBRANT","label":"Célébrant"}],
          "events":[{"id":"e","title":"Messe","startsAt":"2027-03-27T06:00:00","endsAt":"2027-03-27T07:00:00","place":"Église","status":"PUBLISHED","assignments":[{"roleCode":"CELEBRANT","participantId":"p"}]}]}
        """);
        var rows=LiturgySnapshot.rows(snapshot);
        assertEquals(1,rows.size());assertEquals("Célébrant : Prêtre test",rows.get(0).path("team").asText());
        assertEquals("Publié",rows.get(0).path("status").asText());assertFalse(rows.toString().contains("private"));
    }
    @Test void removedAndConflictedSlotsHaveExplicitWarnings()throws Exception {
        var source=new ObjectMapper().readTree("{\"events\":[{\"id\":\"a\",\"status\":\"DRAFT\",\"sourceState\":\"REMOVED\"},{\"id\":\"b\",\"status\":\"DRAFT\",\"sourceState\":\"REVIEW\"}]}");
        var rows=LiturgySnapshot.rows(source);
        assertEquals("Retiré du programme",rows.get(0).path("status").asText());
        assertEquals("Équipe à vérifier",rows.get(1).path("status").asText());
    }
}
