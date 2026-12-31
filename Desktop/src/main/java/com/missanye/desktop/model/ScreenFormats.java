package com.missanye.desktop.model;

import com.fasterxml.jackson.databind.JsonNode;
import java.text.NumberFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** User-facing labels shared by tables, details and activity messages. */
public final class ScreenFormats {
    private ScreenFormats() {}
    public static String state(String state){return switch(state){case "DRAFT"->"Brouillon";case "PENDING"->"En attente d’envoi";case "SENT"->"Envoyée";case "REJECTED"->"À corriger";case "BLOCKED"->"Envoi bloqué";case "SUPERSEDED"->"Remplacée";case "ESPECES_ENREGISTREES","PAYE"->"Payée";case "NON_PAYE"->"À payer";case "EN_ATTENTE"->"En attente";case "VALIDEE"->"Acceptée";case "REJETEE"->"Refusée";case "ANNULEE"->"Annulée";case "TERMINEE"->"Terminée";case "ECHOUE"->"Échouée";default->state;};}
    public static String kind(String kind){return switch(kind){case "CREATE_DEMANDE"->"Nouvelle demande";case "PASTORAL"->"Fiche de la vie pastorale";case "COLLECTION_DRAFT"->"Quête comptée";case "LITURGY_ASSIGNMENTS"->"Équipe d’une messe";case "CASH_PAYMENT"->"Encaissement en espèces";case "UPDATE_INTENTION"->"Intention corrigée";case "VALIDATE_DEMANDE"->"Réponse à une demande";case "DELETE_DEMANDE"->"Demande supprimée";default->"Opération";};}
    public static String money(JsonNode amount){if(!amount.isNumber())return "—";var format=NumberFormat.getNumberInstance(Locale.FRANCE);format.setMaximumFractionDigits(0);return format.format(amount.decimalValue())+" F CFA";}
    public static String faithful(JsonNode demand){String name=(demand.path("prenomFidele").asText("").trim()+" "+demand.path("nomFidele").asText("").trim()).trim();return name.isEmpty()?"Un(e) chrétien(ne)":name;}
    public static boolean matchesDemand(JsonNode demand,String query){
        if(query==null||query.isBlank())return true;String text=query.trim().toLowerCase(Locale.ROOT);
        String searchable=reference(demand)+" "+faithful(demand)+" "+demand.path("telFidele").asText("")+" "+demand.path("intention").asText("")+" "+demand.path("typeDemandeLibelle").asText("");if(searchable.toLowerCase(Locale.ROOT).contains(text))return true;
        String number=text.replaceAll("[^0-9]","");return number.length()>=4&&demand.path("telFidele").asText().replaceAll("[^0-9]","").contains(number);
    }
    public static String details(JsonNode demand){
        var dates=new ArrayList<String>();for(var d:demand.path("datesCelebration"))dates.add(date(d.asText("")));if(dates.isEmpty()&&!demand.path("dateDebut").asText("").isBlank())dates.add(date(demand.path("dateDebut").asText("")));
        return "Code de suivi : "+reference(demand)+"\nFidèle : "+faithful(demand)+"\nTéléphone : "+demand.path("telFidele").asText("")+"\nMontant : "+money(demand.path("montant"))+"\nPaiement : "+state(demand.path("statutPaiement").asText(""))+"\nCélébrations : "+String.join(", ",dates)+"\nIntention : "+demand.path("intention").asText("");
    }
    public static String role(String role){return switch(role){case "SUPER_ADMIN"->"Administrateur plateforme";case "ADMIN"->"Administrateur";case "SECRETAIRE"->"Secrétaire";case "CURE"->"Curé";case "VICAIRE"->"Vicaire";case "COMPTABLE_LOCAL"->"Comptable paroissial";case "COMPTABLE"->"Comptable";case "LECTEUR"->"Lecteur";case "CATECHISTE"->"Catéchiste";default->role.replace('_',' ');};}
    public static String date(String date){try{return LocalDate.parse(date.substring(0,10)).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));}catch(Exception e){return "—";}}
    /** 06:30:00 devient 06:30 ; un texte qui n'est pas une heure reste inchangé. */
    public static String time(String time){try{return LocalTime.parse(time).format(DateTimeFormatter.ofPattern("HH:mm"));}catch(Exception e){return time;}}
    public static String dates(JsonNode demand){
        var dates=new ArrayList<String>();for(var d:demand.path("datesCelebration"))dates.add(date(d.asText("")));
        if(dates.isEmpty()&&!demand.path("dateDebut").asText("").isBlank())dates.add(date(demand.path("dateDebut").asText("")));
        return dates.isEmpty()?"—":dates.size()<=3?String.join(", ",dates):String.join(", ",dates.subList(0,2))+" et "+(dates.size()-2)+" autres dates";
    }
    private static final Locale FR=Locale.FRANCE;
    private static String capital(String text){return text.isEmpty()?text:text.substring(0,1).toUpperCase(FR)+text.substring(1);}
    /** 18 h 30, ou 6 h quand l'heure est ronde. */
    public static String hour(LocalTime time){return time.getHour()+"\u00a0h"+(time.getMinute()==0?"":"\u00a0"+String.format("%02d",time.getMinute()));}
    public static String hour(String time){try{return hour(LocalTime.parse(time));}catch(Exception e){return time;}}
    public static String day(LocalDate day){return capital(day.format(DateTimeFormatter.ofPattern("EEE d MMM",FR)));}
    public static String longDay(LocalDate day){return capital(day.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy",FR)));}
    /** « Lundi 28 décembre » : titre de la page d'accueil. */
    public static String today(LocalDate day){return capital(day.format(DateTimeFormatter.ofPattern("EEEE d MMMM",FR)));}
    public static String lower(String text){return text.isEmpty()?text:text.substring(0,1).toLowerCase(FR)+text.substring(1);}
    /** Date et heure d'un événement, à l'heure de Lomé quand un décalage est fourni. */
    public static String moment(String value){
        LocalDateTime moment;try{moment=OffsetDateTime.parse(value).atZoneSameInstant(ZoneId.of("Africa/Lome")).toLocalDateTime();}catch(Exception local){try{moment=LocalDateTime.parse(value);}catch(Exception invalid){return date(value);}}
        return day(moment.toLocalDate())+", "+hour(moment.toLocalTime());
    }
    public static String month(YearMonth month){return capital(month.format(DateTimeFormatter.ofPattern("LLLL yyyy",FR)));}
    public static String longDay(String day){try{return longDay(LocalDate.parse(day.substring(0,10)));}catch(Exception e){return "—";}}
    /** Dates de célébration dans l'ordre, une seule fois chacune. */
    public static List<LocalDate> days(JsonNode demand){
        var days=new TreeSet<LocalDate>();for(var d:demand.path("datesCelebration"))try{days.add(LocalDate.parse(d.asText("").substring(0,10)));}catch(Exception ignored){}
        if(days.isEmpty())try{days.add(LocalDate.parse(demand.path("dateDebut").asText("").substring(0,10)));}catch(Exception ignored){}
        return List.copyOf(days);
    }
    /** « Dim. 6 janv., 18 h 30 », ou « 9 messes dès le 6 janv. ». */
    public static String mass(JsonNode demand,JsonNode catalogue,boolean full){
        var days=days(demand);if(days.isEmpty())return "—";
        if(days.size()>1)return days.size()+" messes, "+(full?"du "+longDay(days.get(0)).toLowerCase(FR)+" au "+longDay(days.get(days.size()-1)).toLowerCase(FR):"dès "+day(days.get(0)).toLowerCase(FR));
        var time=com.missanye.desktop.service.IntentionSheet.time(demand,catalogue,days.get(0));return (full?longDay(days.get(0)):day(days.get(0)))+(time==null?"":", "+hour(time));
    }
    private static boolean closed(JsonNode demand){return Set.of("REJETEE","ANNULEE").contains(demand.path("statutValidation").asText(""))||Set.of("REJETEE","ANNULEE").contains(demand.path("statutDemande").asText(""));}
    public static boolean paid(JsonNode demand){return demand.path("localCashReceived").asBoolean()||Set.of("PAYE","ESPECES_ENREGISTREES").contains(demand.path("statutPaiement").asText(""));}
    public static boolean toAnswer(JsonNode demand){return demand.path("validationRequise").asBoolean()&&!demand.path("localDecisionRecorded").asBoolean()&&!closed(demand)&&!"VALIDEE".equals(demand.path("statutValidation").asText(""));}
    public static boolean toCollect(JsonNode demand){return !closed(demand)&&!paid(demand)&&!toAnswer(demand)&&!demand.path("localReconciliationRequired").asBoolean()&&!"EN_ATTENTE".equals(demand.path("statutPaiement").asText(""));}
    /** Ce que le secrétariat doit savoir en premier : la prochaine chose à faire, ou où en est la demande. */
    public static String step(JsonNode demand){
        if(demand.path("localReconciliationRequired").asBoolean())return "À vérifier";
        if(closed(demand))return state("REJETEE".equals(demand.path("statutValidation").asText(""))?"REJETEE":demand.path("statutDemande").asText("").isBlank()?demand.path("statutValidation").asText(""):demand.path("statutDemande").asText(""));
        if(paid(demand))return "Payée";
        if(toAnswer(demand))return "À accepter";
        if("EN_ATTENTE".equals(demand.path("statutPaiement").asText("")))return "Paiement en cours";
        return "À payer"+(demand.path("montant").isNumber()?", "+money(demand.path("montant")).replace(" F CFA"," F"):"");
    }
    public static boolean toDo(JsonNode demand){return demand.path("localReconciliationRequired").asBoolean()||toAnswer(demand)||toCollect(demand);}
    public static boolean upcoming(JsonNode demand,LocalDate today){var days=days(demand);return !closed(demand)&&!days.isEmpty()&&!days.get(days.size()-1).isBefore(today);}
    /** Rappel d'une demande dans une fenêtre de confirmation. */
    public static String summary(JsonNode demand,JsonNode catalogue){
        String phone=demand.path("telFidele").asText("");
        return demand.path("intention").asText("—")+"\n\n"+faithful(demand)+(phone.isBlank()?"":", "+phone)+"\n"+mass(demand,catalogue,true)+"\n"+money(demand.path("montant"));
    }
    /** Fiche courte de la demande sélectionnée : qui, quand, combien, puis l'intention. */
    public static String card(JsonNode demand){
        String phone=demand.path("telFidele").asText("");
        return (demand.path("localReconciliationRequired").asBoolean()?"À VÉRIFIER — ":"")+reference(demand)+" · "+faithful(demand)+(phone.isBlank()?"":" · "+phone)
            +"\nMesse : "+dates(demand)+" · "+money(demand.path("montant"))+" · "+state(demand.path("statutPaiement").asText(""))
            +"\nIntention : "+demand.path("intention").asText("—");
    }
    public static String reference(JsonNode entry){String local=entry.path("localReference").asText();return local.isBlank()?entry.path("result").path("codeSuivie").asText(entry.path("codeSuivie").asText("En cours de création")):local;}
}
