package com.missanye.desktop;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.missanye.desktop.admin.CollectionSnapshot;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class CollectionSnapshotTest {
 @Test void nullAmountsStayUnknownAndActorDataIsNotCached()throws Exception{
  var source=new ObjectMapper().readTree("""
  {"categories":[{"code":"FIRST","label":"Première quête"}],"entries":[{"id":"a","title":"Quête","collectedOn":"2026-09-13","status":"DRAFT","computedTotal":null,"createdBy":"private","reason":"private","lines":[{"categoryCode":"FIRST","amount":null,"place":"Église"}]}]}
  """);
  var rows=CollectionSnapshot.rows(source);assertTrue(rows.get(0).path("montantQuete").isNull());assertTrue(rows.get(0).path("detailQuete").asText().contains("À renseigner"));assertFalse(rows.toString().contains("private"));
 }
}
