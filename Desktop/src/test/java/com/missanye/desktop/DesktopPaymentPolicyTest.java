package com.missanye.desktop;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.missanye.desktop.model.DesktopPaymentPolicy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class DesktopPaymentPolicyTest {
    @Test void explicitModeWinsOverMisleadingLabelsAndInactiveCashIsExcluded(){
        var json=new ObjectMapper();var payments=json.createArrayNode();payments.addObject().put("publicId","online").put("mode","FLOOZ").put("libelle","Espèces");payments.addObject().put("publicId","cash").put("mode","ESPECES").put("libelle","Comptoir paroissial");payments.addObject().put("publicId","inactive").put("mode","ESPECES").put("isActive",false);payments.addObject().put("publicId","unknown").put("libelle","Espèces");
        assertEquals(1,DesktopPaymentPolicy.choices(payments).size());assertEquals("cash",DesktopPaymentPolicy.choices(payments).get(0).path("publicId").asText());DesktopPaymentPolicy.validate(payments,"cash");assertThrows(IllegalArgumentException.class,()->DesktopPaymentPolicy.validate(payments,"online"));
    }
}
