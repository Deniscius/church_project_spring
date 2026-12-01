package com.missanye.desktop.admin;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.missanye.desktop.api.ApiClient;
import com.missanye.desktop.repository.LocalStore;
import java.time.*;
import java.util.*;

/** Account-scoped projections omit contacts even when the online session can read them. */
public final class PastoralWorkspace {
    private static final ObjectMapper JSON=new ObjectMapper();
    private final ApiClient api;private final LocalStore store;private final String parish,owner;
    public PastoralWorkspace(ApiClient api,LocalStore store,String parish){this.api=api;this.store=store;this.parish=parish;this.owner=store.owner();UUID.fromString(parish);}
    private String cache(String domain,LocalDate date){return "pastoral-workspace:"+owner+":"+parish+":"+domain+":"+date.withDayOfMonth(1);}
    private void permit(String domain)throws Exception{if(!store.permits(switch(domain){case "collections"->"collection:read";case "liturgy"->"schedule:read";default->"pastoral:read";}))throw new IllegalArgumentException("Vous ne disposez pas des droits nécessaires.");}
    public JsonNode load(String domain,LocalDate date)throws Exception{
        permit(domain);String key=cache(domain,date);if(api==null){var cached=store.get(key);if(!cached.isObject())throw new IllegalArgumentException("Connectez-vous une première fois pour consulter ce mois.");return cached;}
        var first=date.withDayOfMonth(1);var last=first.plusMonths(1).minusDays(1);JsonNode result;
        if(domain.equals("collections")){
            var root=JSON.createObjectNode();var entries=root.putArray("entries");
            for(int page=0;page<10;page++){var part=api.get("paroisses/"+parish+"/quetes?month="+first+"&page="+page+"&size=100");entries.addAll((ArrayNode)part.path("entries"));root.set("categories",part.path("categories"));root.put("closed",part.path("closed").asBoolean());
                if(entries.size()>=part.path("total").asLong())break;if(page==9)throw new IllegalArgumentException("Le registre dépasse 1 000 comptages. Utilisez la recherche paginée web.");
            }result=root;
        }else result=api.get("paroisses/"+parish+(domain.equals("liturgy")?"/liturgie":"/pastorale")+"?from="+first+"&to="+last);
        var safe=result.deepCopy();if(domain.equals("pastoral")){((ObjectNode)safe).put("contactsVisible",false);for(var person:safe.path("people")){var v=(ObjectNode)person.path("values");v.putNull("email");v.putNull("phone");v.put("updateContacts",false);}}
        ((ObjectNode)safe).put("cachedAt",java.time.Instant.now().toString());store.put(key,safe);return safe;
    }
    public boolean online(){return api!=null;}
    public JsonNode preview(java.nio.file.Path file)throws Exception{permit("pastoral");if(api==null)throw new IllegalArgumentException("Connectez-vous pour vérifier le document.");return api.previewPastoralWord(parish,file);}
    public JsonNode cached(String domain,LocalDate date)throws Exception{permit(domain);return store.get(cache(domain,date));}
    public JsonNode queue(String domain,String entityId,long version,ObjectNode values,String rejectedId)throws Exception{
        permit(domain);var payload=JSON.createObjectNode().put("paroissePublicId",parish).put("version",version);if(entityId!=null)payload.put("entityId",entityId);
        String kind;
        if(domain.equals("pastoral")){kind="PASTORAL";var command=values.deepCopy();command.put("entityId",entityId).put("version",version);payload.set("values",command);}
        else{kind=domain.equals("collections")?"COLLECTION_DRAFT":"LITURGY_ASSIGNMENTS";values.put("version",version);payload.set("values",values);}
        return rejectedId==null?store.queueDomain(kind,payload):store.resolveDomain(rejectedId,payload);
    }
    public List<ObjectNode> pending(String domain)throws Exception{
        String kind=switch(domain){case "collections"->"COLLECTION_DRAFT";case "liturgy"->"LITURGY_ASSIGNMENTS";default->"PASTORAL";};
        var rows=new ArrayList<ObjectNode>();for(var e:store.entries())if(kind.equals(e.path("kind").asText())&&owner.equals(e.path("createdBy").asText())&&parish.equals(e.path("parish").asText())&&!Set.of("SENT","SUPERSEDED","ARCHIVED").contains(e.path("state").asText()))rows.add(e);return rows;
    }
    public boolean writable(String domain)throws Exception{return store.permits(switch(domain){case "collections"->"collection:write";case "liturgy"->"schedule:manage";default->"pastoral:manage";});}
}
