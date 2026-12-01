package com.missanye.desktop.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.util.*;

/** Read-only monthly projection. No private contact information enters the local cache. */
public final class LiturgySnapshot {
    private LiturgySnapshot() {}
    public static ArrayNode rows(JsonNode snapshot) {
        var rows=new ObjectMapper().createArrayNode();
        var names=new HashMap<String,String>();var roles=new HashMap<String,String>();
        snapshot.path("participants").forEach(p->names.put(p.path("id").asText(),p.path("name").asText()));
        snapshot.path("roles").forEach(r->roles.put(r.path("code").asText(),r.path("label").asText()));
        for(var event:snapshot.path("events")) {
            var row=rows.addObject();row.put("publicId",event.path("id").asText());
            for(var key:List.of("title","startsAt","endsAt","place"))row.put(key,event.path(key).asText());
            row.put("status",event.path("sourceState").asText().equals("REMOVED")?"Retiré du programme":event.path("sourceState").asText().equals("REVIEW")?"Équipe à vérifier":switch(event.path("status").asText()) {case "PUBLISHED"->"Publié";case "CANCELLED"->"Annulé";default->"Brouillon";});
            var team=new ArrayList<String>();for(var a:event.path("assignments"))team.add(roles.getOrDefault(a.path("roleCode").asText(),"Service")+" : "+names.getOrDefault(a.path("participantId").asText(),"Intervenant"));
            row.put("team",String.join("\n",team));
        }
        return rows;
    }
}
