package com.missanye.desktop.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.missanye.desktop.model.ScreenFormats;
import com.missanye.printing.ReceiptPdf;
import java.time.*;
import java.util.*;

/** Same receipt as the web, printed from the local copy. Transport state stays in the journal. */
public final class LocalReceipt {
    private LocalReceipt(){}
    public static byte[] render(JsonNode parish,JsonNode demand){
        byte[] logo=null;try{String encoded=parish.path("logoBase64").asText("");if(!encoded.isBlank())logo=Base64.getDecoder().decode(encoded);}catch(IllegalArgumentException ignored){/* Printable without a logo. */}
        boolean received=demand.path("localCashReceived").asBoolean(),paid=received||"PAYE".equals(demand.path("statutPaiement").asText());
        String status=paid?"Payée":switch(demand.path("statutPaiement").asText()){case "EN_ATTENTE"->"Paiement en cours";case "ECHOUE"->"Paiement échoué";default->"Non payée";};
        String mode=received?"Espèces":demand.path("typePaiementLibelle").asText(demand.path("receiptPayment").asText(""));
        var dates=new ArrayList<LocalDate>();for(var day:demand.path("datesCelebration"))add(dates,day.asText());if(dates.isEmpty())add(dates,demand.path("dateDebut").asText());
        return ReceiptPdf.render(new ReceiptPdf.Receipt(
            new ReceiptPdf.Parish(parish.path("nom").asText("Paroisse"),parish.path("adresse").asText(""),parish.path("telephone").asText(""),parish.path("email").asText(""),logo),
            demand.path("localReference").asText(demand.path("codeSuivie").asText()),demand.path("refFacture").asText(""),paid,status,
            demand.path("localQuotedMontant").asLong(),0,mode,received||mode.toLowerCase(Locale.FRENCH).startsWith("esp"),
            demand.path("intention").asText(""),demand.path("receiptType").asText(demand.path("typeDemandeLibelle").asText("")),dates,
            time(demand.path("heurePersonnalisee").asText(demand.path("receiptTime").asText(""))),ScreenFormats.faithful(demand),demand.path("telFidele").asText(""),recorded(demand.path("localRecordedAt").asText()),
            demand.path("enregistreParNom").asText(""),demand.path("encaisseurNom").asText("")));
    }
    private static void add(List<LocalDate> dates,String value){try{dates.add(LocalDate.parse(value));}catch(Exception ignored){/* No date yet. */}}
    private static LocalTime time(String value){try{return LocalTime.parse(value);}catch(Exception none){return null;}}
    private static LocalDateTime recorded(String value){try{return Instant.parse(value).atZone(ZoneId.of("Africa/Lome")).toLocalDateTime();}catch(Exception ignored){try{return LocalDateTime.parse(value);}catch(Exception none){return null;}}}
}
