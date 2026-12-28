package com.missanye.desktop;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.missanye.desktop.model.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;

class CelebrationPlannerTest {
    private final ObjectMapper json=new ObjectMapper();private final CelebrationPlanner planner=new CelebrationPlanner(Clock.fixed(Instant.parse("2026-12-01T06:00:00Z"),ZoneId.of("Africa/Lome")));
    private ObjectNode plan(){return json.createObjectNode().put("publicId","plan").put("natureForfait","NORMALE").put("nombreCelebration",1).put("nombreJour",1);}
    private ObjectNode schedule(String id,String day,String hour){return json.createObjectNode().put("publicId",id).put("jourSemaine",day).put("heureCelebration",hour);}
    @Test void programmeFiltersWeekdayAndOneOffUniqueOverridesWeeklySchedule(){
        var all=json.createArrayNode().add(schedule("mon","LUNDI","08:00").putNull("dateSpecifique").putNull("natureHonoraire")).add(schedule("tue","MARDI","06:30"));var type=json.createObjectNode();var plan=plan();var date=LocalDate.parse("2027-01-11");
        assertEquals("mon",planner.schedules(all,date,type,plan).get(0).path("publicId").asText());
        all.add(schedule("solemn","LUNDI","09:00").put("dateSpecifique",date.toString()).put("uniqueSurParoisse",true));assertEquals(1,planner.schedules(all,date,type,plan).size());assertEquals("solemn",planner.schedules(all,date,type,plan).get(0).path("publicId").asText());
    }
    @Test void personalizedDayReplacesWeeklyAndOtherOneOffSlotsLikeWebProgramme(){
        var day=LocalDate.parse("2027-01-11");var all=json.createArrayNode().add(schedule("weekly","LUNDI","08:00")).add(schedule("unique","LUNDI","09:00").put("dateSpecifique",day.toString()).put("uniqueSurParoisse",true)).add(schedule("override","LUNDI","10:00").put("dateSpecifique",day.toString()).put("programmeJourOverride",true));
        assertEquals(java.util.List.of("override"),planner.schedules(all,day,json.createObjectNode(),plan()).stream().map(s->s.path("publicId").asText()).toList());
        assertEquals("weekly",planner.schedules(all,day.plusWeeks(1),json.createObjectNode(),plan()).get(0).path("publicId").asText());
    }
    @Test void seriesRespectsAllowedDaysAndWindowWhileThirtyUsesConsecutiveDates(){
        var plan=plan().put("nombreCelebration",3).put("nombreJour",5);plan.putArray("joursCelebrationAutorises").add("VENDREDI").add("LUNDI").add("MARDI");var type=json.createObjectNode();
        assertEquals(java.util.List.of(LocalDate.parse("2027-01-15"),LocalDate.parse("2027-01-18"),LocalDate.parse("2027-01-19")),planner.dates(LocalDate.parse("2027-01-15"),type,plan));
        plan.put("nombreJour",3);assertThrows(IllegalArgumentException.class,()->planner.dates(LocalDate.parse("2027-01-15"),type,plan));plan.put("nombreCelebration",30).put("nombreJour",30);assertEquals(LocalDate.parse("2027-02-13"),planner.dates(LocalDate.parse("2027-01-15"),type,plan).get(29));
    }
    @Test void customHourRequiresSpecialAuthorizedTariffAndCannotBypassUniqueMass(){
        var type=json.createObjectNode();var plan=plan().put("heurePersonnalise",true);var request=json.createObjectNode().put("dateDebut","2027-01-11").put("heurePersonnalisee","10:00");request.putArray("datesCelebration").add("2027-01-11");var all=json.createArrayNode();
        assertFalse(CelebrationPlanner.customAllowed(type,plan));assertThrows(IllegalArgumentException.class,()->planner.validate(request,type,plan,all));plan.put("natureForfait","SPECIALE");planner.validate(request,type,plan,all);
        all.add(schedule("unique","LUNDI","08:00").put("dateSpecifique","2027-01-11").put("uniqueSurParoisse",true));assertThrows(IllegalArgumentException.class,()->planner.validate(request,type,plan,all));
    }
    @Test void incompatibleDaysAndMinimumNoticeAreRejectedAndSundayTariffIsSelected(){
        var type=json.createObjectNode().put("delaiMinimumHeures",24);type.putArray("joursCelebrationAutorises").add("LUNDI");var plan=plan();plan.putArray("joursCelebrationAutorises").add("MARDI");assertThrows(IllegalArgumentException.class,()->planner.allowedDays(type,plan));
        var normal=plan();var sunday=plan().put("publicId","sunday").put("natureForfait","DOMINICALE");var all=json.createArrayNode().add(schedule("early","MARDI","08:00"));
        assertTrue(planner.schedules(all,LocalDate.parse("2026-12-01"),json.createObjectNode().put("delaiMinimumHeures",24),normal).isEmpty());assertEquals("sunday",planner.preferredPlan(json.createArrayNode().add(normal).add(sunday),normal,all,LocalDate.parse("2027-01-10")).path("publicId").asText());
    }
    @Test void sundayCannotBeFinalizedWithAnOrdinaryQuoteButTheSundayTariffIsOffered(){
        var normal=plan();var sunday=plan().put("publicId","sunday").put("natureForfait","DOMINICALE").put("montantForfait",5000);
        var date=LocalDate.of(2027,1,10);var all=json.createArrayNode().add(schedule("sun","DIMANCHE","08:00"));var request=json.createObjectNode().put("dateDebut",date.toString()).put("horairePublicId","sun");
        assertTrue(planner.schedules(all,date,json.createObjectNode(),normal).isEmpty());
        assertTrue(assertThrows(IllegalArgumentException.class,()->planner.validate(request,json.createObjectNode(),normal,all)).getMessage().contains("dominical"));
        assertEquals(5000,planner.preferredPlan(json.createArrayNode().add(normal).add(sunday),normal,all,date).path("montantForfait").asInt());
        planner.validate(request,json.createObjectNode(),sunday,all);
        assertThrows(IllegalArgumentException.class,()->planner.preferredPlan(json.createArrayNode().add(normal),normal,all,date));
    }
    @Test void selectedProgrammeSlotDeterminesNatureInsteadOfAnUnrelatedSlot(){
        var date=LocalDate.of(2027,1,10);var normal=plan();var special=plan().put("natureForfait","SPECIALE").put("publicId","special");var sunday=plan().put("natureForfait","DOMINICALE").put("publicId","sunday");
        var all=json.createArrayNode().add(schedule("special-slot","DIMANCHE","10:00").put("dateSpecifique",date.toString()).put("natureHonoraire","SPECIALE")).add(schedule("weekly","DIMANCHE","08:00"));
        var plans=json.createArrayNode().add(normal).add(sunday).add(special);
        assertEquals("sunday",planner.preferredPlan(plans,normal,all,date,"weekly").path("publicId").asText());
        assertEquals("special",planner.preferredPlan(plans,normal,all,date,"special-slot").path("publicId").asText());
        ((ObjectNode)all.get(0)).put("natureHonoraire","NORMALE");
        assertEquals(normal,planner.preferredPlan(plans,sunday,all,date,"special-slot"));
    }
    @Test void explicitSundayPlanFindsNextCompatibleSundayAndSkipsWrongDayTariffs(){
        var normal=plan();var sunday=plan().put("natureForfait","DOMINICALE").put("publicId","sunday");sunday.putArray("joursCelebrationAutorises").add("DIMANCHE");
        var all=json.createArrayNode().add(schedule("sun","DIMANCHE","08:00"));
        assertEquals(LocalDate.of(2027,1,17),planner.nextAllowedDate(LocalDate.of(2027,1,11),json.createObjectNode(),sunday,all));
        sunday.putArray("joursCelebrationAutorises").add("LUNDI");assertThrows(IllegalArgumentException.class,()->planner.preferredPlan(json.createArrayNode().add(normal).add(sunday),normal,all,LocalDate.of(2027,1,10)));
    }
    @Test void aMultiCelebrationFormulaKeepsItsNatureWhenCrossingSunday(){
        var series=plan().put("nombreCelebration",3).put("nombreJour",3);var first=LocalDate.of(2027,1,9);var all=json.createArrayNode().add(schedule("sat","SAMEDI","08:00")).add(schedule("sun","DIMANCHE","08:00")).add(schedule("mon","LUNDI","08:00"));
        var request=json.createObjectNode().put("dateDebut",first.toString());var dates=request.putArray("datesCelebration");var slots=request.putArray("celebrationSlots");String[] ids={"sat","sun","mon"};for(int i=0;i<3;i++){dates.add(first.plusDays(i).toString());slots.addObject().put("date",first.plusDays(i).toString()).put("horairePublicId",ids[i]);}
        planner.validate(request,json.createObjectNode(),series,all);assertEquals(series,planner.preferredPlan(json.createArrayNode().add(series),series,all,first.plusDays(1)));
    }
    @Test void aDatedParishCelebrationCanOverrideOrdinaryWeekdayRestrictions(){
        var date=LocalDate.of(2027,1,13);var type=json.createObjectNode();type.putArray("joursCelebrationAutorises").add("DIMANCHE");var sunday=plan().put("natureForfait","DOMINICALE");sunday.putArray("joursCelebrationAutorises").add("DIMANCHE");
        var all=json.createArrayNode().add(schedule("dated","MERCREDI","08:00").put("dateSpecifique",date.toString()).put("natureHonoraire","DOMINICALE"));
        assertTrue(planner.allowedStart(type,sunday,all,date));assertEquals(1,planner.schedules(all,date,type,sunday).size());planner.validate(json.createObjectNode().put("dateDebut",date.toString()).put("horairePublicId","dated"),type,sunday,all);
        assertFalse(planner.allowedStart(type,sunday,all,date.plusWeeks(1)));
    }
    @Test void phoneLookupAndDefaultNameMatchBusinessPresentation(){
        var demand=json.createObjectNode().put("telFidele","+22890123456");assertTrue(ScreenFormats.matchesDemand(demand,"90 12 34 56"));assertTrue(ScreenFormats.matchesDemand(demand,"+228 90-12-34-56"));assertFalse(ScreenFormats.matchesDemand(demand,"99999999"));assertEquals("Un(e) chrétien(ne)",ScreenFormats.faithful(demand.putNull("nomFidele").putNull("prenomFidele")));
    }
    @Test void labelsNeverExposeInternalCodesAndLocalPhonesAreAccepted(){
        assertEquals("Échouée",ScreenFormats.state("ECHOUE"));assertEquals("06:30",ScreenFormats.time("06:30:00"));assertEquals("midi",ScreenFormats.time("midi"));
        assertEquals("À payer",com.missanye.desktop.admin.ParishModules.label("NON_PAYE"));assertEquals("En attente",com.missanye.desktop.admin.ParishModules.label("EN_ATTENTE"));assertEquals("Carte bancaire",com.missanye.desktop.admin.ParishModules.label("CARTE_BANCAIRE"));
        for(String typed:new String[]{"90 12 34 56","+228 90-12-34-56","00228 90123456","22890123456"})assertEquals("+22890123456",com.missanye.desktop.model.RequestValidation.phone(typed));
        assertEquals("+33612345678",com.missanye.desktop.model.RequestValidation.phone("+33 6 12 34 56 78"));assertEquals("9012",com.missanye.desktop.model.RequestValidation.phone("90 12"));
    }
    @Test void nextStepIsTheSameForTheListAndTheHomePage(){
        var demand=json.createObjectNode().put("montant",2000).put("statutPaiement","NON_PAYE").put("statutValidation","EN_ATTENTE").put("validationRequise",true);
        assertEquals("À accepter",ScreenFormats.step(demand));assertTrue(ScreenFormats.toAnswer(demand));assertFalse(ScreenFormats.toCollect(demand));
        demand.put("statutValidation","VALIDEE");assertTrue(ScreenFormats.toCollect(demand));assertTrue(ScreenFormats.step(demand).startsWith("À payer"));
        demand.put("localReconciliationRequired",true);assertFalse(ScreenFormats.toCollect(demand));assertTrue(ScreenFormats.toDo(demand));demand.put("localReconciliationRequired",false);
        demand.put("statutPaiement","EN_ATTENTE");assertFalse(ScreenFormats.toCollect(demand),"Un paiement en cours ne doit pas être encaissé une seconde fois");
        demand.put("statutPaiement","PAYE");assertEquals("Payée",ScreenFormats.step(demand));assertFalse(ScreenFormats.toDo(demand));
        demand.put("statutPaiement","NON_PAYE").put("statutValidation","REJETEE");assertEquals("Refusée",ScreenFormats.step(demand));assertFalse(ScreenFormats.toDo(demand));
        assertEquals("8\u00a0h",ScreenFormats.hour("08:00:00"));assertEquals("6\u00a0h\u00a030",ScreenFormats.hour("06:30"));
    }
}
