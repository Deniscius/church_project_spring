package com.missanye.desktop.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.util.*;

/** Per-parish read projection. Does not cache actor IDs, motives or online payment balances. */
public final class CollectionSnapshot {
    private CollectionSnapshot() {}
    public static ArrayNode rows(JsonNode page) {
        var result=new ObjectMapper().createArrayNode();var categories=new HashMap<String,String>();
        page.path("categories").forEach(c->categories.put(c.path("code").asText(),c.path("label").asText()));
        for(var e:page.path("entries")){
            var row=result.addObject();row.put("publicId",e.path("id").asText());row.put("title",e.path("title").asText());row.put("dateRecette",e.path("collectedOn").asText());
            row.put("publication",switch(e.path("status").asText()){case "VALIDATED"->"Validé";case "SUBMITTED"->"À valider";case "CANCELLED"->"Annulé";default->"Brouillon";});
            if(e.path("computedTotal").isNumber())row.put("montantQuete",e.path("computedTotal").asLong());else row.putNull("montantQuete");
            var lines=new ArrayList<String>();for(var l:e.path("lines"))lines.add(categories.getOrDefault(l.path("categoryCode").asText(),"Recette")+" · "+l.path("place").asText()+" : "+(l.path("amount").isNumber()?l.path("amount").asText()+" F CFA":"À renseigner"));row.put("detailQuete",String.join("\n",lines));
        }return result;
    }
}
