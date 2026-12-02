package com.missanye.desktop;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.missanye.desktop.api.ApiClient;
import com.missanye.desktop.repository.LocalStore;
import com.missanye.desktop.service.SyncService;
import com.missanye.desktop.admin.PastoralWorkspace;
import com.sun.net.httpserver.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.net.InetSocketAddress;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
class DomainRecoveryTest {
    @TempDir Path temp;private final ObjectMapper json=new ObjectMapper();
    private ObjectNode session(boolean allowed){var s=json.createObjectNode();s.putObject("user").put("id","alice").putArray("permissions").add("pastoral:read");if(allowed)((ArrayNode)s.path("user").path("permissions")).add("pastoral:manage");s.putArray("paroisses").addObject().put("id",TestRequests.PARISH);return s;}
    private LocalStore store()throws Exception{var s=LocalStore.unlock(temp.resolve("data.sqlite"),"https://api.example/","alice","Local password 1234!".toCharArray(),"alice");s.put("session",session(true));s.put("parishes",session(true).path("paroisses"));return s;}
    private ObjectNode payload(){var p=json.createObjectNode().put("paroissePublicId",TestRequests.PARISH).put("entityId",UUID.randomUUID().toString()).put("version",0);var c=p.putObject("values").put("entityId",p.path("entityId").asText()).put("version",0).put("kind","STRUCTURE");c.putObject("values").put("name","CPP").put("kind","CPP").put("active",true);return p;}
    private static void reply(HttpExchange e,int status,String body)throws java.io.IOException{byte[] b=body.getBytes(java.nio.charset.StandardCharsets.UTF_8);e.sendResponseHeaders(status,b.length);e.getResponseBody().write(b);e.close();}
    @Test void lostResponseRetryKeepsOperationIdAndDoesNotDuplicate()throws Exception{
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var attempts=new AtomicInteger();var first=new AtomicReference<String>();var idsMatch=new AtomicBoolean(true);
        server.createContext("/auth/me",e->reply(e,200,session(true).toString()));server.createContext("/desktop/operations",e->{var op=json.readTree(e.getRequestBody());String id=op.path("operationId").asText();if(first.get()==null)first.set(id);else idsMatch.set(first.get().equals(id));if(attempts.incrementAndGet()==1)reply(e,503,"{}");else reply(e,200,json.createObjectNode().put("publicId",op.path("payload").path("entityId").asText()).put("paroissePublicId",TestRequests.PARISH).put("version",1).toString());});server.start();
        try(var s=store()){var op=s.queueDomain("PASTORAL",payload());var sync=new SyncService(s,new ApiClient("http://127.0.0.1:"+server.getAddress().getPort()));assertThrows(ApiClient.ApiException.class,sync::synchronize);assertEquals("PENDING",s.get("entry:"+op.path("id").asText()).path("state").asText());sync.synchronize();sync.synchronize();assertEquals(2,attempts.get());assertTrue(idsMatch.get());assertEquals("SENT",s.get("entry:"+op.path("id").asText()).path("state").asText());}finally{server.stop(0);}
    }
    @Test void permissionRevokedBeforeRetryPreventsTransmission()throws Exception{
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var sent=new AtomicInteger();server.createContext("/auth/me",e->reply(e,200,session(false).toString()));server.createContext("/desktop/operations",e->{sent.incrementAndGet();reply(e,403,"{}");});server.start();
        try(var s=store()){var op=s.queueDomain("PASTORAL",payload());new SyncService(s,new ApiClient("http://127.0.0.1:"+server.getAddress().getPort())).synchronize();assertEquals(0,sent.get());assertEquals("BLOCKED",s.get("entry:"+op.path("id").asText()).path("state").asText());}finally{server.stop(0);}
    }
    @Test void conflictRequiresManualVersionAndPreservesTheOriginalPayload()throws Exception{
        try(var s=store()){var original=s.queueDomain("PASTORAL",payload());original.put("state","REJECTED");s.put("entry:"+original.path("id").asText(),original);var reviewed=(ObjectNode)original.path("payload").deepCopy();reviewed.put("version",3);((ObjectNode)reviewed.path("values")).put("version",3);var replacement=s.resolveDomain(original.path("id").asText(),reviewed);assertNotEquals(original.path("id"),replacement.path("id"));assertEquals(0,s.get("entry:"+original.path("id").asText()).path("payload").path("version").asInt());assertEquals("SUPERSEDED",s.get("entry:"+original.path("id").asText()).path("state").asText());assertEquals(3,replacement.path("payload").path("version").asInt());}
    }
    @Test void desktopCacheOmitsPrivateContactsAndDoesNotCrossAccountOrMonth()throws Exception{
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.createContext("/paroisses/",e->reply(e,200,"{\"people\":[{\"id\":\"p\",\"version\":1,\"values\":{\"name\":\"Personne\",\"email\":\"private@example.test\",\"phone\":\"secret\"}}]}"));server.start();
        try(var s=store()){var workspace=new PastoralWorkspace(new ApiClient("http://127.0.0.1:"+server.getAddress().getPort()),s,TestRequests.PARISH);workspace.load("pastoral",LocalDate.of(2027,1,1));var offline=new PastoralWorkspace(null,s,TestRequests.PARISH);assertFalse(offline.load("pastoral",LocalDate.of(2027,1,1)).toString().contains("private@example.test"));assertThrows(IllegalArgumentException.class,()->offline.load("pastoral",LocalDate.of(2027,2,1)));}finally{server.stop(0);}
    }
}
