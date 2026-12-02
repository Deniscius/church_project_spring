package com.eyram.dev.church_project_spring.business.service.pastoral;

import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.*;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.utils.SecurityUtils;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.fasterxml.jackson.databind.*;
import jakarta.validation.Validator;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor @Transactional
@PreAuthorize("hasAuthority('pastoral:read')")
public class PastoralService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final Validator validator;
    private final ParoisseRepository parishes;
    private final TenantAccessService access;
    private static final Map<EntityKind,String> TABLES=Map.of(EntityKind.STRUCTURE,"pastoral_structure",EntityKind.PERSON,"liturgy_participant",EntityKind.MANDATE,"pastoral_mandate",EntityKind.YEAR,"pastoral_year",EntityKind.ACTIVITY,"pastoral_activity");
    private boolean has(String permission){var a=SecurityContextHolder.getContext().getAuthentication();return a!=null&&a.getAuthorities().stream().anyMatch(x->permission.equals(x.getAuthority()));}
    private Paroisse parish(UUID id,boolean write){
        var p=parishes.findByPublicIdAndStatusDelFalse(id).orElseThrow(()->new com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException("Fiche introuvable"));
        if(write)access.checkCatalogWriteAccess(p);else access.checkParoisseAccess(p);
        if(write)jdbc.queryForList("SELECT pg_advisory_xact_lock(?)",p.getId());
        return p;
    }
    private <T> T decode(JsonNode node,Class<T> type){
        if(node==null||!node.isObject())throw new BusinessRuleException("Données invalides.");
        try{T value=json.treeToValue(node,type);if(!validator.validate(value).isEmpty())throw new BusinessRuleException("Complétez les champs requis avec des valeurs valides.");return value;}
        catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw new BusinessRuleException("Format des données invalide.");}
    }
    private JsonNode canonical(JsonNode node){
        if(node.isObject()){var result=json.createObjectNode();var keys=new TreeSet<String>();node.fieldNames().forEachRemaining(keys::add);keys.forEach(k->result.set(k,canonical(node.get(k))));return result;}
        if(node.isArray()){var result=json.createArrayNode();node.forEach(v->result.add(canonical(v)));return result;}return node;
    }
    private String hash(Command c){try{return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(canonical(json.valueToTree(c)))));}catch(Exception ex){throw new IllegalStateException(ex);}}
    private long version(long pid,EntityKind kind,UUID id){var rows=jdbc.query("SELECT version FROM "+TABLES.get(kind)+" WHERE public_id=? AND paroisse_id=?",(r,n)->r.getLong(1),id,pid);return rows.isEmpty()?-1:rows.get(0);}
    private void exists(long pid,String table,UUID id){if(id!=null&&jdbc.queryForObject("SELECT count(*) FROM "+table+" WHERE public_id=? AND paroisse_id=?",Long.class,id,pid)==0)throw new BusinessRuleException("Référence introuvable dans cette paroisse.");}
    @PreAuthorize("hasAuthority('pastoral:manage')")
    public Saved command(UUID parishId,Command c){
        var p=parish(parishId,true);long pid=p.getId();var actor=SecurityUtils.getCurrentUserPublicId();
        if(actor==null)throw new org.springframework.security.access.AccessDeniedException("Identité requise");
        var fingerprint=hash(c);
        var receipts=jdbc.queryForList("SELECT * FROM pastoral_operation WHERE public_id=? AND paroisse_id=?",c.operationId(),pid);
        if(!receipts.isEmpty()){
            var r=receipts.get(0);if(!actor.equals(r.get("actor_id"))||!fingerprint.equals(r.get("request_hash")))throw new BusinessRuleException("Identifiant d’opération déjà utilisé.");
            return new Saved((UUID)r.get("entity_id"),((Number)r.get("entity_version")).longValue(),true);
        }
        long current=version(pid,c.kind(),c.entityId());
        if(current>=0&&current!=c.version())throw new BusinessRuleException("Cette fiche a changé. Conservez votre saisie et comparez la version du serveur.");
        // Never let an unknown foreign UUID turn an update into a create.
        if(current<0&&c.version()!=0)throw new com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException("Fiche introuvable");
        switch(c.kind()){
            case STRUCTURE->structure(pid,c,decode(c.values(),Structure.class),current);
            case PERSON->person(pid,c,decode(c.values(),Person.class),current);
            case MANDATE->mandate(pid,c,decode(c.values(),Mandate.class),current);
            case YEAR->year(pid,c,decode(c.values(),PastoralYear.class),current);
            case ACTIVITY->activity(pid,c,decode(c.values(),Activity.class),current);
        }
        long saved=version(pid,c.kind(),c.entityId());
        jdbc.update("INSERT INTO pastoral_operation(public_id,paroisse_id,actor_id,request_hash,entity_id,entity_version) VALUES (?,?,?,?,?,?)",c.operationId(),pid,actor,fingerprint,c.entityId(),saved);
        return new Saved(c.entityId(),saved,false);
    }
    @PreAuthorize("hasAuthority('pastoral:manage')")
    public List<Saved> importDrafts(UUID parishId,List<Command> commands){
        if(commands==null||commands.isEmpty()||commands.size()>100)throw new BusinessRuleException("Sélectionnez entre 1 et 100 fiches.");
        if(commands.stream().anyMatch(c->c==null||!validator.validate(c).isEmpty()||c.version()!=0))throw new BusinessRuleException("L’import crée uniquement de nouvelles fiches après aperçu.");
        var ids=new HashSet<UUID>();for(var c:commands)if(!ids.add(c.entityId()))throw new BusinessRuleException("Une fiche apparaît deux fois dans cet import.");
        var results=new ArrayList<Saved>();for(var c:commands){
            long pid=parish(parishId,true).getId();
            if(version(pid,c.kind(),c.entityId())>=0&&jdbc.queryForObject("SELECT count(*) FROM pastoral_operation WHERE public_id=? AND paroisse_id=?",Long.class,c.operationId(),pid)==0)throw new BusinessRuleException("L’import ne remplace pas une fiche existante.");
            results.add(command(parishId,c));
        }return List.copyOf(results);
    }
    @PreAuthorize("hasAuthority('pastoral:manage')")
    public List<PastoralDocxPreview.Row> preview(UUID parishId,byte[] file){parish(parishId,false);return PastoralDocxPreview.read(file);}
    private void structure(long pid,Command c,Structure v,long current){
        Long choir=null;if(v.choirId()!=null){
            if(v.kind()!=StructureKind.CHOIR)throw new BusinessRuleException("Le rattachement à une chorale exige le type Chorale.");
            choir=jdbc.query("SELECT id FROM chorale WHERE public_id=? AND paroisse_id=? AND status_del=false",(r,n)->r.getLong(1),v.choirId(),pid).stream().findFirst().orElseThrow(()->new BusinessRuleException("Chorale introuvable."));
            if(jdbc.queryForObject("SELECT count(*) FROM pastoral_structure WHERE choir_id=? AND public_id<>?",Long.class,choir,c.entityId())>0)throw new BusinessRuleException("Cette chorale est déjà présente dans l’annuaire.");
        }
        if(current<0)jdbc.update("INSERT INTO pastoral_structure(public_id,paroisse_id,name,kind,choir_id,active) VALUES (?,?,?,?,?,?)",c.entityId(),pid,v.name().trim(),v.kind().name(),choir,v.active());
        else jdbc.update("UPDATE pastoral_structure SET name=?,kind=?,choir_id=?,active=?,version=version+1 WHERE public_id=? AND paroisse_id=?",v.name().trim(),v.kind().name(),choir,v.active(),c.entityId(),pid);
    }
    private void person(long pid,Command c,Person v,long current){
        if(current>=0){String kind=jdbc.queryForObject("SELECT kind FROM liturgy_participant WHERE public_id=? AND paroisse_id=?",String.class,c.entityId(),pid);if(!kind.equals(v.kind()))throw new BusinessRuleException("Le type de l’intervenant existant est conservé.");
            if(jdbc.queryForObject("SELECT choir_id IS NOT NULL FROM liturgy_participant WHERE public_id=? AND paroisse_id=?",Boolean.class,c.entityId(),pid))throw new BusinessRuleException("Modifiez le nom de la chorale dans Chorales.");
            jdbc.update("UPDATE liturgy_participant SET name=?,version=version+1 WHERE public_id=? AND paroisse_id=?",v.name().trim(),c.entityId(),pid);
        }else{
            jdbc.update("INSERT INTO liturgy_participant(public_id,paroisse_id,name,kind,version) VALUES (?,?,?,?,1)",c.entityId(),pid,v.name().trim(),v.kind());
            // No service is inferred from an administrative responsibility.
        }
        if(!has("pastoral:contacts")){
            if(v.email()!=null||v.phone()!=null)throw new org.springframework.security.access.AccessDeniedException("Coordonnées privées non autorisées");
        }else if(v.updateContacts()) jdbc.update("INSERT INTO pastoral_contact(participant_id,paroisse_id,email,phone) VALUES (?,?,?,?) ON CONFLICT(participant_id) DO UPDATE SET email=excluded.email,phone=excluded.phone",c.entityId(),pid,v.email(),v.phone());
    }
    private void mandate(long pid,Command c,Mandate v,long current){
        exists(pid,"liturgy_participant",v.participantId());exists(pid,"pastoral_structure",v.structureId());
        if(v.endsOn()!=null&&v.endsOn().isBefore(v.startsOn()))throw new BusinessRuleException("La fin du mandat doit suivre son début.");
        if(current<0)jdbc.update("INSERT INTO pastoral_mandate(public_id,paroisse_id,participant_id,structure_id,responsibility,starts_on,ends_on) VALUES (?,?,?,?,?,?,?)",c.entityId(),pid,v.participantId(),v.structureId(),v.responsibility().trim(),v.startsOn(),v.endsOn());
        else jdbc.update("UPDATE pastoral_mandate SET participant_id=?,structure_id=?,responsibility=?,starts_on=?,ends_on=?,version=version+1 WHERE public_id=? AND paroisse_id=?",v.participantId(),v.structureId(),v.responsibility().trim(),v.startsOn(),v.endsOn(),c.entityId(),pid);
    }
    private PastoralYear yearValue(long pid,UUID id){return jdbc.query("SELECT * FROM pastoral_year WHERE public_id=? AND paroisse_id=?",(r,n)->new PastoralYear(r.getString("name"),r.getObject("starts_on",LocalDate.class),r.getObject("ends_on",LocalDate.class),r.getString("zone")),id,pid).stream().findFirst().orElseThrow(()->new BusinessRuleException("Année pastorale introuvable."));}
    private void year(long pid,Command c,PastoralYear v,long current){
        if(v.endsOn().isBefore(v.startsOn())||v.endsOn().isAfter(v.startsOn().plusYears(2)))throw new BusinessRuleException("Période pastorale invalide (deux ans maximum).");
        try{ZoneId.of(v.zone());}catch(DateTimeException ex){throw new BusinessRuleException("Fuseau horaire invalide.");}
        if(jdbc.queryForObject("SELECT count(*) FROM pastoral_activity WHERE paroisse_id=? AND year_id=? AND (starts_on<? OR coalesce(ends_on,starts_on)>?)",Long.class,pid,c.entityId(),v.startsOn(),v.endsOn())>0)throw new BusinessRuleException("Les activités existantes doivent rester dans l’année pastorale.");
        if(current>=0&&!yearValue(pid,c.entityId()).zone().equals(v.zone())&&jdbc.queryForObject("SELECT count(*) FROM pastoral_activity WHERE paroisse_id=? AND year_id=?",Long.class,pid,c.entityId())>0)throw new BusinessRuleException("Le fuseau d’une année comportant des activités est conservé.");
        if(current<0)jdbc.update("INSERT INTO pastoral_year(public_id,paroisse_id,name,starts_on,ends_on,zone) VALUES (?,?,?,?,?,?)",c.entityId(),pid,v.name().trim(),v.startsOn(),v.endsOn(),v.zone());
        else jdbc.update("UPDATE pastoral_year SET name=?,starts_on=?,ends_on=?,zone=?,version=version+1 WHERE public_id=? AND paroisse_id=?",v.name().trim(),v.startsOn(),v.endsOn(),v.zone(),c.entityId(),pid);
    }
    private void activity(long pid,Command c,Activity v,long current){
        PastoralCalendar.validate(v,yearValue(pid,v.yearId()));exists(pid,"pastoral_structure",v.structureId());
        if(v.state()!=State.DRAFT)throw new BusinessRuleException("La reprise et l’import enregistrent uniquement des brouillons. Confirmez en ligne.");
        if(current>=0&&!"DRAFT".equals(jdbc.queryForObject("SELECT status FROM pastoral_activity WHERE public_id=? AND paroisse_id=?",String.class,c.entityId(),pid)))throw new BusinessRuleException("Repassez cette activité en brouillon en ligne avant modification.");
        validateCelebration(pid,v);
        if(v.afterCelebrationId()!=null&&!yearValue(pid,v.yearId()).zone().equals("Africa/Lome"))throw new BusinessRuleException("La célébration liée utilise le fuseau Africa/Lome.");
        Object[] args={v.yearId(),v.structureId(),v.title().trim(),v.startsOn(),v.endsOn(),v.time(),v.durationMinutes(),v.frequency().name(),v.weekday()==null?null:v.weekday().name(),v.afterCelebrationId(),v.place().trim(),c.entityId(),pid};
        if(current<0)jdbc.update("INSERT INTO pastoral_activity(year_id,structure_id,title,starts_on,ends_on,at_time,duration_minutes,frequency,weekday,after_celebration_id,place,public_id,paroisse_id,status) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,'DRAFT')",args);
        else jdbc.update("UPDATE pastoral_activity SET year_id=?,structure_id=?,title=?,starts_on=?,ends_on=?,at_time=?,duration_minutes=?,frequency=?,weekday=?,after_celebration_id=?,place=?,version=version+1 WHERE public_id=? AND paroisse_id=?",args);
    }
    private void validateCelebration(long pid,Activity activity){
        if(activity.afterCelebrationId()==null)return;
        var sources=jdbc.queryForList("SELECT starts_at,status,source_state FROM liturgy_event WHERE public_id=? AND paroisse_id=? AND kind='MASS'",activity.afterCelebrationId(),pid);
        if(sources.isEmpty())throw new BusinessRuleException("La messe liée est introuvable dans cette paroisse.");
        var source=sources.get(0);
        if(!activity.startsOn().equals(((java.sql.Timestamp)source.get("starts_at")).toLocalDateTime().toLocalDate())||"CANCELLED".equals(source.get("status"))||"REMOVED".equals(source.get("source_state")))throw new BusinessRuleException("La messe a été déplacée ou retirée : vérifiez le lien avant confirmation.");
    }
    private List<Map<String,Object>> activities(long pid,String extra,Object... values){
        var params=new ArrayList<Object>();params.add(pid);params.addAll(Arrays.asList(values));
        return jdbc.query("SELECT * FROM pastoral_activity WHERE paroisse_id=?"+extra+" ORDER BY starts_on NULLS LAST,title LIMIT 1001",(r,n)->{
            var a=new Activity(r.getString("title"),r.getObject("year_id",UUID.class),r.getObject("structure_id",UUID.class),r.getObject("starts_on",LocalDate.class),r.getObject("ends_on",LocalDate.class),r.getObject("at_time",LocalTime.class),r.getInt("duration_minutes"),Frequency.valueOf(r.getString("frequency")),r.getString("weekday")==null?null:DayOfWeek.valueOf(r.getString("weekday")),r.getObject("after_celebration_id",UUID.class),r.getString("place"),State.valueOf(r.getString("status")));
            return row(r.getObject("public_id",UUID.class),r.getLong("version"),a);
        },params.toArray());
    }
    private Map<String,Object> row(UUID id,long version,Object value){return Map.of("id",id,"version",version,"values",json.valueToTree(value));}
    @Transactional(readOnly=true)
    public Map<String,Object> snapshot(UUID parishId,LocalDate from,LocalDate to){
        // Validate before any query; each projection is bounded and never silently truncated.
        PastoralCalendar.dates(new Activity("",UUID.randomUUID(),null,null,null,null,1,Frequency.ONCE,null,null,"",State.DRAFT),from,to);
        long pid=parish(parishId,false).getId();
        var structures=jdbc.query("SELECT s.*,c.public_id choir_public_id,coalesce(c.nom,s.name) display_name FROM pastoral_structure s LEFT JOIN chorale c ON c.id=s.choir_id WHERE s.paroisse_id=? ORDER BY display_name LIMIT 2001",(r,n)->row(r.getObject("public_id",UUID.class),r.getLong("version"),new Structure(r.getString("display_name"),StructureKind.valueOf(r.getString("kind")),r.getObject("choir_public_id",UUID.class),r.getBoolean("active"))),pid);
        boolean contacts=has("pastoral:contacts");
        var people=jdbc.query("SELECT p.*,coalesce(c.nom,p.name) display_name"+(contacts?",pc.email,pc.phone":"")+" FROM liturgy_participant p LEFT JOIN chorale c ON c.id=p.choir_id"+(contacts?" LEFT JOIN pastoral_contact pc ON pc.participant_id=p.public_id AND pc.paroisse_id=p.paroisse_id":"")+" WHERE p.paroisse_id=? ORDER BY display_name LIMIT 2001",(r,n)->row(r.getObject("public_id",UUID.class),r.getLong("version"),new Person(r.getString("display_name"),r.getString("kind"),contacts?r.getString("email"):null,contacts?r.getString("phone"):null)),pid);
        var mandates=jdbc.query("SELECT * FROM pastoral_mandate WHERE paroisse_id=? ORDER BY starts_on DESC LIMIT 2001",(r,n)->row(r.getObject("public_id",UUID.class),r.getLong("version"),new Mandate(r.getObject("participant_id",UUID.class),r.getObject("structure_id",UUID.class),r.getString("responsibility"),r.getObject("starts_on",LocalDate.class),r.getObject("ends_on",LocalDate.class))),pid);
        var years=jdbc.query("SELECT * FROM pastoral_year WHERE paroisse_id=? ORDER BY starts_on DESC LIMIT 101",(r,n)->row(r.getObject("public_id",UUID.class),r.getLong("version"),new PastoralYear(r.getString("name"),r.getObject("starts_on",LocalDate.class),r.getObject("ends_on",LocalDate.class),r.getString("zone"))),pid);
        var events=activities(pid," AND (starts_on IS NULL OR (starts_on<=? AND coalesce(ends_on,starts_on)>=?))",to,from);
        if(structures.size()>2000||people.size()>2000||mandates.size()>2000||years.size()>100||events.size()>1000)throw new BusinessRuleException("Volume trop important : réduisez la période ou archivez les fiches inutilisées.");
        var sources=new HashMap<UUID,Map<String,Object>>();
        for(var source:jdbc.queryForList("SELECT e.public_id,e.starts_at,e.ends_at,e.status,e.source_state FROM liturgy_event e WHERE e.paroisse_id=? AND EXISTS(SELECT 1 FROM pastoral_activity a WHERE a.paroisse_id=e.paroisse_id AND a.after_celebration_id=e.public_id AND a.starts_on<=? AND coalesce(a.ends_on,a.starts_on)>=?)",pid,to,from))sources.put((UUID)source.get("public_id"),source);
        var occurrences=new ArrayList<Occurrence>();
        for(var item:events){var a=decode((JsonNode)item.get("values"),Activity.class);UUID id=(UUID)item.get("id");
            for(var d:PastoralCalendar.dates(a,from,to)){
                LocalDateTime start=a.time()==null?null:d.atTime(a.time());String timing=start==null?"Heure à préciser":"Heure fixe";
                if(a.afterCelebrationId()!=null){
                    var s=sources.get(a.afterCelebrationId());
                    if(s!=null){var sourceDate=((java.sql.Timestamp)s.get("starts_at")).toLocalDateTime().toLocalDate();
                        if(sourceDate.equals(d)&&!"CANCELLED".equals(s.get("status"))&&!"REMOVED".equals(s.get("source_state"))){start=((java.sql.Timestamp)s.get("ends_at")).toLocalDateTime();timing="Après la messe (fin prévue)";}else timing="Célébration déplacée ou retirée : à vérifier";
                    }
                }
                LocalDateTime end=start==null?null:(a.frequency()==Frequency.ONCE&&a.endsOn()!=null&&a.endsOn().isAfter(d)?a.endsOn().atTime(start.toLocalTime()).plusMinutes(a.durationMinutes()):start.plusMinutes(a.durationMinutes()));
                occurrences.add(new Occurrence(id,a.title(),d,start,end,a.place(),a.state(),a.structureId(),timing));
                if(occurrences.size()>5000)throw new BusinessRuleException("Trop d’occurrences : réduisez la période.");
            }
        }
        occurrences.sort(Comparator.comparing(Occurrence::date).thenComparing(Occurrence::title));
        var celebrations=jdbc.queryForList("SELECT public_id AS id,starts_at AS \"startsAt\",ends_at AS \"endsAt\",title,source_state AS \"sourceState\" FROM liturgy_event WHERE paroisse_id=? AND kind='MASS' AND status<>'CANCELLED' AND source_state<>'REMOVED' AND starts_at>=? AND starts_at<? ORDER BY starts_at LIMIT 1001",pid,from.atStartOfDay(),to.plusDays(1).atStartOfDay());
        var choirs=jdbc.queryForList("SELECT public_id AS id,nom AS name FROM chorale WHERE paroisse_id=? AND status_del=false AND is_active=true ORDER BY nom LIMIT 2001",pid);
        if(celebrations.size()>1000||choirs.size()>2000)throw new BusinessRuleException("Trop de célébrations ou chorales : réduisez la période.");
        return Map.of("celebrations",celebrations,"choirs",choirs,"structures",structures,"people",people,"mandates",mandates,"years",years,"activities",events,"occurrences",occurrences,"contactsVisible",contacts);
    }
    @PreAuthorize("hasAuthority('pastoral:publish')")
    public void transition(UUID parishId,UUID id,long expected,State status){
        long pid=parish(parishId,true).getId();
        if(version(pid,EntityKind.ACTIVITY,id)!=expected||expected==0)throw new BusinessRuleException("Cette activité a changé.");
        var rows=activities(pid," AND public_id=?",id);var a=decode((JsonNode)rows.get(0).get("values"),Activity.class);
        if(status==State.CONFIRMED){if(a.startsOn()==null)throw new BusinessRuleException("Fixez la date avant confirmation.");PastoralCalendar.validate(a,yearValue(pid,a.yearId()));validateCelebration(pid,a);}
        jdbc.update("UPDATE pastoral_activity SET status=?,version=version+1 WHERE public_id=? AND paroisse_id=?",status.name(),id,pid);
    }
}
