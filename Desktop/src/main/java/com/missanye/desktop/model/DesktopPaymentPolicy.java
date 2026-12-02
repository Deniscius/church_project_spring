package com.missanye.desktop.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

/** The desktop collects cash only; the payment label is never used as an authorization rule. */
public final class DesktopPaymentPolicy {
    private DesktopPaymentPolicy() {}
    public static boolean cash(JsonNode payment){return "ESPECES".equals(payment.path("mode").asText())&&payment.path("isActive").asBoolean(true)&&!payment.path("statusDel").asBoolean();}
    public static ArrayNode choices(JsonNode payments){var result=new ObjectMapper().createArrayNode();for(var payment:payments)if(cash(payment))result.add(payment);return result;}
    public static void validate(JsonNode payments,String id){for(var payment:payments)if(id.equals(payment.path("publicId").asText())&&cash(payment))return;throw new IllegalArgumentException("Sur le desktop, seul le paiement en espèces est disponible. Choisissez le mode espèces du catalogue actualisé.");}
}
