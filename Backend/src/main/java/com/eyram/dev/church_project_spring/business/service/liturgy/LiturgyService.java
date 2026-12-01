package com.eyram.dev.church_project_spring.business.service.liturgy;

import static com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyModels.*;
import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
@PreAuthorize("hasAuthority('schedule:read')")
public class LiturgyService {
    private final JdbcTemplate jdbc;
    private final LiturgyProgrammeSync programme;
    private final com.fasterxml.jackson.databind.ObjectMapper json;
    private final ParoisseRepository parishes;
    private final TenantAccessService access;
    private final AdministrativeAuditService audit;
    private static final List<Role> DEFAULT_ROLES=List.of(
        new Role("CELEBRANT","Célébrant principal"),new Role("CONCELEBRANT","Concélébrant"),
        new Role("FIRST_READING","Première lecture"),new Role("PSALM","Psaume"),
        new Role("SECOND_READING","Deuxième lecture"),new Role("FIDEI_CUSTOS","Fidei custos"),
        new Role("SERVERS","Servants d’autel"),new Role("CHOIR","Chorale"),new Role("ASSOCIATION","Association"));

    private Paroisse parish(UUID id,boolean write) {
        var p=parishes.findByPublicIdAndStatusDelFalse(id).orElseThrow(()->new ResourceNotFoundException("Paroisse introuvable"));
        if(write) access.checkCatalogWriteAccess(p); else access.checkParoisseAccess(p);
        // Serialize all planning writes per parish, including absence and publication checks.
        if(write) jdbc.queryForList("SELECT pg_advisory_xact_lock(?)",p.getId());
        return p;
    }
    private void changed(Paroisse p,String action,UUID id,String detail) {
        audit.record("LITURGY_"+action,"LITURGY",id,p.getPublicId(),detail);
    }
    private void defaults(long parish) {
        for(var role:DEFAULT_ROLES) jdbc.update("INSERT INTO liturgy_role(paroisse_id,code,label) VALUES (?,?,?) ON CONFLICT DO NOTHING",parish,role.code(),role.label());
    }
    private List<Role> roles(long parish) {
        var stored=jdbc.query("SELECT code,label FROM liturgy_role WHERE paroisse_id=? ORDER BY code",(r,n)->new Role(r.getString(1),r.getString(2)),parish);
        var map=new TreeMap<String,Role>(); DEFAULT_ROLES.forEach(r->map.put(r.code(),r));stored.forEach(r->map.put(r.code(),r));
        return List.copyOf(map.values());
    }
    // All snapshot queries must see the same revision while another user edits the team.
    @Transactional
    public Snapshot snapshot(UUID parishId,LocalDate from,LocalDate to) {
        if(from==null||to==null||to.isBefore(from)||to.isAfter(from.plusDays(370))) throw new BusinessRuleException("Choisissez une période de 371 jours maximum.");
        var p=parish(parishId,false);long pid=p.getId();
        programme.ensureRange(pid,p.getPublicId(),p.getNom().substring(0,Math.min(150,p.getNom().length())),from,to);
        var qualifications=new HashMap<UUID,List<String>>();
        jdbc.query("SELECT participant_id,role_code FROM liturgy_participant_service WHERE paroisse_id=? ORDER BY role_code",r->{qualifications.computeIfAbsent(r.getObject(1,UUID.class),k->new ArrayList<>()).add(r.getString(2));},pid);
        var people=jdbc.query("SELECT p.*,coalesce(c.nom,p.name) display_name,(p.active AND (p.choir_id IS NULL OR (c.is_active AND NOT c.status_del))) effective_active,c.public_id choir_public_id FROM liturgy_participant p LEFT JOIN chorale c ON c.id=p.choir_id WHERE p.paroisse_id=? ORDER BY p.name LIMIT 2001",(r,n)->new Participant(r.getObject("public_id",UUID.class),r.getString("display_name"),ParticipantKind.valueOf(r.getString("kind")),r.getBoolean("effective_active"),r.getObject("choir_public_id",UUID.class),List.copyOf(qualifications.getOrDefault(r.getObject("public_id",UUID.class),List.of())),r.getLong("version")),pid);
        var links=new HashMap<UUID,List<Assignment>>();
        jdbc.query("SELECT a.* FROM liturgy_assignment a JOIN liturgy_event e ON e.public_id=a.event_id AND e.paroisse_id=a.paroisse_id WHERE e.paroisse_id=? AND e.ends_at>? AND e.starts_at<? ORDER BY a.role_code,a.participant_id",r->{links.computeIfAbsent(r.getObject("event_id",UUID.class),k->new ArrayList<>()).add(new Assignment(r.getObject("participant_id",UUID.class),r.getString("role_code")));},pid,from.atStartOfDay(),to.plusDays(1).atStartOfDay());
        var events=jdbc.query("SELECT * FROM liturgy_event WHERE paroisse_id=? AND ends_at>? AND starts_at<? ORDER BY starts_at,public_id LIMIT 1001",(r,n)->event(r,links),pid,from.atStartOfDay(),to.plusDays(1).atStartOfDay());
        var absences=jdbc.query("SELECT * FROM liturgy_absence WHERE paroisse_id=? AND starts_at<? AND ends_at>? ORDER BY starts_at LIMIT 2001",(r,n)->new Absence(r.getObject("public_id",UUID.class),r.getObject("participant_id",UUID.class),r.getTimestamp("starts_at").toLocalDateTime(),r.getTimestamp("ends_at").toLocalDateTime()),pid,to.plusDays(1).atStartOfDay(),from.atStartOfDay());
        if(events.size()>1000||people.size()>2000||absences.size()>2000) throw new BusinessRuleException("Volume trop important : réduisez la période ou archivez les intervenants inutilisés.");
        return new Snapshot(people,roles(pid),events,absences);
    }
    private Event event(ResultSet r,Map<UUID,List<Assignment>> links)throws SQLException {
        var id=r.getObject("public_id",UUID.class);
        return new Event(id,r.getString("title"),Kind.valueOf(r.getString("kind")),r.getTimestamp("starts_at").toLocalDateTime(),r.getTimestamp("ends_at").toLocalDateTime(),r.getString("place"),Status.valueOf(r.getString("status")),r.getLong("version"),List.copyOf(links.getOrDefault(id,List.of())),r.getObject("source_horaire_id",UUID.class),r.getObject("source_date",java.time.LocalDate.class),r.getString("source_state"));
    }
    @PreAuthorize("hasAuthority('schedule:manage')")
    public UUID participant(UUID parishId,ParticipantInput input) {
        var p=parish(parishId,true);defaults(p.getId());Long choir=null;
        if(input.choirId()!=null) {
            if(input.kind()!=ParticipantKind.GROUP) throw new BusinessRuleException("Une chorale doit être un groupe.");
            choir=jdbc.query("SELECT id FROM chorale WHERE public_id=? AND paroisse_id=? AND status_del=false AND is_active=true",(r,n)->r.getLong(1),input.choirId(),p.getId()).stream().findFirst().orElseThrow(()->new ResourceNotFoundException("Chorale introuvable"));
            var existing=jdbc.query("SELECT public_id FROM liturgy_participant WHERE choir_id=? AND paroisse_id=?",(r,n)->r.getObject(1,UUID.class),choir,p.getId());
            if(!existing.isEmpty()) return existing.get(0);
        }
        var id=UUID.randomUUID();
        jdbc.update("INSERT INTO liturgy_participant(public_id,paroisse_id,name,kind,choir_id) VALUES (?,?,?,?,?)",id,p.getId(),input.name().trim(),input.kind().name(),choir);
        saveServices(p.getId(),id,input.kind(),input.serviceCodes());
        changed(p,"PARTICIPANT_CREATED",id,"Intervenant créé");return id;
    }
    private List<String> defaultServices(ParticipantKind kind){return switch(kind){case PRIEST->List.of("CELEBRANT","CONCELEBRANT");case PERSON->List.of("FIRST_READING","PSALM","SECOND_READING");case GROUP->List.of("CHOIR","ASSOCIATION","FIDEI_CUSTOS","SERVERS");};}
    private void saveServices(long pid,UUID id,ParticipantKind kind,List<String> requested){
        var codes=requested==null?defaultServices(kind):requested;
        var available=roles(pid).stream().map(Role::code).toList();
        if(codes.isEmpty()||!available.containsAll(codes))throw new BusinessRuleException("Choisissez au moins un service connu.");
        if(kind!=ParticipantKind.PRIEST&&codes.stream().anyMatch(c->Set.of("CELEBRANT","CONCELEBRANT").contains(c)))throw new BusinessRuleException("Le service de célébrant nécessite un prêtre.");
        jdbc.update("DELETE FROM liturgy_participant_service WHERE participant_id=? AND paroisse_id=?",id,pid);
        for(var code:new LinkedHashSet<>(codes))jdbc.update("INSERT INTO liturgy_participant_service VALUES (?,?,?)",id,pid,code);
    }
    @PreAuthorize("hasAuthority('schedule:manage')")
    public void updateParticipant(UUID parishId,UUID id,ParticipantUpdate input){
        var p=parish(parishId,true);var request=input.participant();
        var old=jdbc.queryForList("SELECT * FROM liturgy_participant WHERE public_id=? AND paroisse_id=?",id,p.getId());
        if(old.isEmpty())throw new ResourceNotFoundException("Intervenant introuvable");var row=old.get(0);
        if(((Number)row.get("version")).longValue()!=input.version())throw new BusinessRuleException("Cet intervenant a changé. Actualisez la liste.");
        if(row.get("choir_id")!=null){
            var choir=jdbc.queryForObject("SELECT public_id FROM chorale WHERE id=? AND paroisse_id=?",UUID.class,row.get("choir_id"),p.getId());
            if(!Objects.equals(choir,request.choirId())||request.kind()!=ParticipantKind.GROUP)throw new BusinessRuleException("Le rattachement d’une chorale existante est conservé.");
        }else if(request.choirId()!=null)throw new BusinessRuleException("Ajoutez la chorale depuis la liste des chorales existantes.");
        var codes=request.serviceCodes()==null?defaultServices(request.kind()):request.serviceCodes();
        var required=jdbc.query("SELECT DISTINCT a.role_code FROM liturgy_assignment a JOIN liturgy_event e ON e.public_id=a.event_id AND e.paroisse_id=a.paroisse_id WHERE a.paroisse_id=? AND a.participant_id=? AND e.starts_at>=CURRENT_TIMESTAMP AT TIME ZONE 'Africa/Lome' AND e.status<>'CANCELLED' AND e.source_state<>'REMOVED'",(r,n)->r.getString(1),p.getId(),id);
        if(!codes.containsAll(required))throw new BusinessRuleException("Remplacez d’abord cet intervenant sur ses services déjà programmés.");
        if(!row.get("kind").equals(request.kind().name())&&jdbc.queryForObject("SELECT count(*) FROM liturgy_assignment WHERE paroisse_id=? AND participant_id=?",Long.class,p.getId(),id)>0)throw new BusinessRuleException("La catégorie d’un intervenant déjà affecté est conservée pour l’historique.");
        saveServices(p.getId(),id,request.kind(),codes);
        jdbc.update("UPDATE liturgy_participant SET name=?,kind=?,version=version+1 WHERE public_id=? AND paroisse_id=?",request.name().trim(),request.kind().name(),id,p.getId());changed(p,"PARTICIPANT_UPDATED",id,"Identité et services liturgiques actualisés");
    }
    @PreAuthorize("hasAuthority('schedule:manage')")
    public void activateParticipant(UUID parishId,UUID id,ParticipantActivation input){
        var p=parish(parishId,true);
        var versions=jdbc.query("SELECT version FROM liturgy_participant WHERE public_id=? AND paroisse_id=?",(r,n)->r.getLong(1),id,p.getId());
        if(versions.isEmpty())throw new ResourceNotFoundException("Intervenant introuvable");
        if(versions.get(0).longValue()!=input.version())throw new BusinessRuleException("Cet intervenant a changé. Actualisez la liste.");
        if(!input.active()&&jdbc.queryForObject("SELECT count(*) FROM liturgy_assignment a JOIN liturgy_event e ON e.public_id=a.event_id AND e.paroisse_id=a.paroisse_id WHERE a.paroisse_id=? AND a.participant_id=? AND e.starts_at>=CURRENT_TIMESTAMP AT TIME ZONE 'Africa/Lome' AND e.status<>'CANCELLED' AND e.source_state<>'REMOVED'",Long.class,p.getId(),id)>0)throw new BusinessRuleException("Remplacez d’abord cet intervenant dans les équipes à venir.");
        if(input.active()&&jdbc.queryForObject("SELECT count(*) FROM liturgy_participant p JOIN chorale c ON c.id=p.choir_id WHERE p.public_id=? AND p.paroisse_id=? AND (NOT c.is_active OR c.status_del)",Long.class,id,p.getId())>0)throw new BusinessRuleException("Réactivez d’abord la chorale dans la rubrique Chorales.");
        jdbc.update("UPDATE liturgy_participant SET active=?,version=version+1 WHERE public_id=? AND paroisse_id=?",input.active(),id,p.getId());changed(p,"PARTICIPANT_ACTIVATION",id,input.active()?"Intervenant réactivé":"Intervenant archivé ; historique conservé");
    }
    @PreAuthorize("hasAuthority('schedule:manage')")
    public void role(UUID parishId,Role role) {
        var p=parish(parishId,true);defaults(p.getId());
        jdbc.update("INSERT INTO liturgy_role(paroisse_id,code,label) VALUES (?,?,?) ON CONFLICT(paroisse_id,code) DO UPDATE SET label=excluded.label",p.getId(),role.code(),role.label().trim());
        changed(p,"ROLE_CHANGED",parishId,"Service liturgique modifié : "+role.code());
    }
    @PreAuthorize("hasAuthority('schedule:manage')")
    public UUID create(UUID parishId,EventInput input) {
        var p=parish(parishId,true);interval(input.startsAt(),input.endsAt());
        if(input.version()!=0) throw new BusinessRuleException("Une création commence à la version zéro.");
        defaults(p.getId());var id=UUID.randomUUID();
        if(input.kind()==Kind.MASS){
            UUID source=programme.sourceForCreation(parishId,input.startsAt());
            var existing=jdbc.query("SELECT public_id FROM liturgy_event WHERE paroisse_id=? AND source_horaire_id=? AND source_date=?",(r,n)->r.getObject(1,UUID.class),p.getId(),source,input.startsAt().toLocalDate());
            if(!existing.isEmpty())return existing.get(0);
            jdbc.update("INSERT INTO liturgy_event(public_id,paroisse_id,title,kind,starts_at,ends_at,place,source_horaire_id,source_date,source_specific,source_origin_id,source_state) SELECT ?,?,?,'MASS',?,?,?,?,?,(date_specifique IS NOT NULL),?,'SYNCED' FROM horaire WHERE public_id=? AND paroisse_id=?",id,p.getId(),input.title().trim(),input.startsAt(),input.endsAt(),input.place().trim(),source,input.startsAt().toLocalDate(),source,source,p.getId());
            changed(p,"EVENT_CREATED",id,"Messe liée au programme créée en brouillon");return id;
        }
        jdbc.update("INSERT INTO liturgy_event(public_id,paroisse_id,title,kind,starts_at,ends_at,place) VALUES (?,?,?,?,?,?,?)",id,p.getId(),input.title().trim(),input.kind().name(),input.startsAt(),input.endsAt(),input.place().trim());
        changed(p,"EVENT_CREATED",id,"Programme créé en brouillon");return id;
    }
    private Event require(long pid,UUID id,long version) {
        var events=jdbc.query("SELECT * FROM liturgy_event WHERE public_id=? AND paroisse_id=? FOR UPDATE",(r,n)->event(r,Map.of()),id,pid);
        if(events.isEmpty()) throw new ResourceNotFoundException("Célébration introuvable");
        var e=events.get(0);if(e.version()!=version) throw new BusinessRuleException("Le programme a changé. Actualisez avant de réessayer.");return e;
    }
    private List<Assignment> assignments(long pid,UUID id) {
        return jdbc.query("SELECT participant_id,role_code FROM liturgy_assignment WHERE paroisse_id=? AND event_id=? ORDER BY role_code,participant_id",(r,n)->new Assignment(r.getObject(1,UUID.class),r.getString(2)),pid,id);
    }
    static void interval(LocalDateTime start,LocalDateTime end) {
        if(start==null||end==null||!end.isAfter(start)||end.isAfter(start.plusDays(7))) throw new BusinessRuleException("La fin doit suivre le début, sur sept jours maximum.");
    }
    private void validate(long pid,UUID id,Kind kind,LocalDateTime start,LocalDateTime end,List<Assignment> links,boolean publishing) {
        if(new HashSet<>(links).size()!=links.size()) throw new BusinessRuleException("Affectation dupliquée.");
        long main=links.stream().filter(a->a.roleCode().equals("CELEBRANT")).count();
        if(main>1||(publishing&&kind==Kind.MASS&&main!=1)) throw new BusinessRuleException("Une messe publiée doit avoir un seul célébrant principal.");
        var roles=roles(pid).stream().map(Role::code).toList();
        for(var a:links) {
            if(!roles.contains(a.roleCode())) throw new BusinessRuleException("Service liturgique inconnu.");
            var people=jdbc.query("SELECT p.kind FROM liturgy_participant p LEFT JOIN chorale c ON c.id=p.choir_id WHERE p.public_id=? AND p.paroisse_id=? AND p.active=true AND (p.choir_id IS NULL OR (c.is_active AND NOT c.status_del))",(r,n)->r.getString(1),a.participantId(),pid);
            if(jdbc.queryForObject("SELECT count(*) FROM liturgy_participant_service WHERE paroisse_id=? AND participant_id=? AND role_code=?",Long.class,pid,a.participantId(),a.roleCode())==0)throw new BusinessRuleException("Cet intervenant n’est pas habilité pour ce service liturgique.");
            if(people.isEmpty()) throw new BusinessRuleException("Intervenant indisponible ou étranger à la paroisse.");
            if(Set.of("CELEBRANT","CONCELEBRANT").contains(a.roleCode())&&!people.get(0).equals("PRIEST")) throw new BusinessRuleException("Ce service nécessite un prêtre.");
            if(jdbc.queryForObject("SELECT count(*) FROM liturgy_absence WHERE paroisse_id=? AND participant_id=? AND starts_at<? AND ends_at>?",Long.class,pid,a.participantId(),end,start)>0) throw new BusinessRuleException("Un intervenant est absent pendant cette célébration.");
            if(jdbc.queryForObject("SELECT count(*) FROM liturgy_assignment a JOIN liturgy_event e ON e.public_id=a.event_id AND e.paroisse_id=a.paroisse_id WHERE a.paroisse_id=? AND a.participant_id=? AND e.public_id<>? AND e.status<>'CANCELLED' AND e.source_state<>'REMOVED' AND e.starts_at<? AND e.ends_at>?",Long.class,pid,a.participantId(),id,end,start)>0) throw new BusinessRuleException("Un intervenant est déjà affecté sur ce créneau.");
        }
    }
    @PreAuthorize("hasAuthority('schedule:manage')")
    public void update(UUID parishId,UUID id,EventInput input) {
        var p=parish(parishId,true);var e=require(p.getId(),id,input.version());editable(e);interval(input.startsAt(),input.endsAt());
        if(e.sourceHoraireId()!=null&&(!input.startsAt().equals(e.startsAt())||input.kind()!=Kind.MASS||!input.title().trim().equals(e.title())))throw new BusinessRuleException("La date et l’heure de cette messe se modifient dans le programme paroissial.");
        validate(p.getId(),id,input.kind(),input.startsAt(),input.endsAt(),assignments(p.getId(),id),false);
        UUID source=e.sourceHoraireId();java.time.LocalDate sourceDate=e.sourceDate();boolean specific=false;
        if(input.kind()==Kind.MASS&&source==null){
            source=programme.sourceForCreation(parishId,input.startsAt());sourceDate=input.startsAt().toLocalDate();
            if(jdbc.queryForObject("SELECT count(*) FROM liturgy_event WHERE paroisse_id=? AND source_horaire_id=? AND source_date=? AND public_id<>?",Long.class,p.getId(),source,sourceDate,id)>0)throw new BusinessRuleException("Une équipe existe déjà sur cette messe. Utilisez la célébration issue du programme.");
        }
        if(source!=null)specific=jdbc.queryForObject("SELECT date_specifique IS NOT NULL FROM horaire WHERE public_id=? AND paroisse_id=?",Boolean.class,source,p.getId());
        jdbc.update("UPDATE liturgy_event SET title=?,kind=?,starts_at=?,ends_at=?,place=?,source_horaire_id=?,source_date=?,source_specific=?,source_origin_id=coalesce(source_origin_id,?),source_state=?,version=version+1 WHERE public_id=? AND paroisse_id=?",input.title().trim(),input.kind().name(),input.startsAt(),input.endsAt(),input.place().trim(),source,sourceDate,specific,source,source==null?"MANUAL":e.sourceState().equals("MANUAL")?"SYNCED":e.sourceState(),id,p.getId());
        changed(p,"EVENT_UPDATED",id,"Brouillon modifié");
    }
    private void editable(Event e) {if(e.status()!=Status.DRAFT) throw new BusinessRuleException("Repassez le programme en brouillon avant modification.");}
    @PreAuthorize("hasAuthority('schedule:manage')")
    public void assign(UUID parishId,UUID id,AssignmentsInput input) {
        var p=parish(parishId,true);var e=require(p.getId(),id,input.version());editable(e);
        validate(p.getId(),id,e.kind(),e.startsAt(),e.endsAt(),input.assignments(),false);
        var before=assignments(p.getId(),id);
        jdbc.update("DELETE FROM liturgy_assignment WHERE event_id=? AND paroisse_id=?",id,p.getId());
        for(var a:input.assignments()) jdbc.update("INSERT INTO liturgy_assignment(event_id,paroisse_id,participant_id,role_code) VALUES (?,?,?,?)",id,p.getId(),a.participantId(),a.roleCode());
        jdbc.update("UPDATE liturgy_event SET version=version+1 WHERE public_id=? AND paroisse_id=?",id,p.getId());
        try {
            jdbc.update("INSERT INTO liturgy_revision(public_id,paroisse_id,event_id,event_version,before_assignments,after_assignments,reason,actor_id) VALUES (?,?,?,?,?::jsonb,?::jsonb,?,nullif(current_setting('app.actor_id',true),'')::uuid)",UUID.randomUUID(),p.getId(),id,e.version()+1,json.writeValueAsString(before),json.writeValueAsString(input.assignments()),input.reason().trim());
        } catch(com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException(ex); }
        changed(p,"ASSIGNMENTS_CHANGED",id,"Affectations révisées ; version "+(e.version()+1));
    }
    @PreAuthorize("hasAuthority('schedule:manage')")
    public void transition(UUID parishId,UUID id,Transition input) {
        var p=parish(parishId,true);var e=require(p.getId(),id,input.version());
        if(e.status()==Status.CANCELLED) throw new BusinessRuleException("Un événement annulé reste archivé.");
        if(e.sourceHoraireId()!=null&&input.status()==Status.CANCELLED)throw new BusinessRuleException("Retirez le créneau depuis le programme paroissial pour annuler cette messe.");
        if(input.status()==Status.PUBLISHED&&e.sourceState().equals("REMOVED"))throw new BusinessRuleException("Ce créneau n’est plus au programme paroissial.");
        if(input.status()==Status.PUBLISHED) validate(p.getId(),id,e.kind(),e.startsAt(),e.endsAt(),assignments(p.getId(),id),true);
        jdbc.update("UPDATE liturgy_event SET status=?,source_state=CASE WHEN source_state='REVIEW' THEN 'SYNCED' ELSE source_state END,version=version+1 WHERE public_id=? AND paroisse_id=?",input.status().name(),id,p.getId());
        changed(p,"STATUS_CHANGED",id,e.status()+" → "+input.status());
    }
    @PreAuthorize("hasAuthority('schedule:manage')")
    public UUID absence(UUID parishId,AbsenceInput input) {
        var p=parish(parishId,true);
        if(!input.endsAt().isAfter(input.startsAt())||input.endsAt().isAfter(input.startsAt().plusDays(370))) throw new BusinessRuleException("Indisponibilité limitée à 370 jours.");
        if(jdbc.queryForObject("SELECT count(*) FROM liturgy_participant WHERE public_id=? AND paroisse_id=? AND active=true",Long.class,input.participantId(),p.getId())!=1) throw new ResourceNotFoundException("Intervenant introuvable");
        if(jdbc.queryForObject("SELECT count(*) FROM liturgy_assignment a JOIN liturgy_event e ON e.public_id=a.event_id AND e.paroisse_id=a.paroisse_id WHERE a.paroisse_id=? AND a.participant_id=? AND e.status<>'CANCELLED' AND e.source_state<>'REMOVED' AND e.starts_at<? AND e.ends_at>?",Long.class,p.getId(),input.participantId(),input.endsAt(),input.startsAt())>0) throw new BusinessRuleException("Remplacez d’abord l’intervenant sur les célébrations concernées.");
        var id=UUID.randomUUID();jdbc.update("INSERT INTO liturgy_absence(public_id,paroisse_id,participant_id,starts_at,ends_at) VALUES (?,?,?,?,?)",id,p.getId(),input.participantId(),input.startsAt(),input.endsAt());changed(p,"ABSENCE_CREATED",id,"Indisponibilité enregistrée");return id;
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> history(UUID parishId,UUID eventId) {
        var p=parish(parishId,false);
        if(jdbc.queryForObject("SELECT count(*) FROM liturgy_event WHERE paroisse_id=? AND public_id=?",Long.class,p.getId(),eventId)!=1) throw new ResourceNotFoundException("Célébration introuvable");
        return jdbc.query("SELECT * FROM liturgy_revision WHERE paroisse_id=? AND event_id=? ORDER BY event_version DESC LIMIT 100",(r,n)->{
            var row=new LinkedHashMap<String,Object>();row.put("version",r.getLong("event_version"));row.put("reason",r.getString("reason"));row.put("createdAt",r.getTimestamp("created_at").toInstant());
            try {row.put("before",json.readTree(r.getString("before_assignments")));row.put("after",json.readTree(r.getString("after_assignments")));} catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw new IllegalStateException(ex);}return row;
        },p.getId(),eventId);
    }
    @PreAuthorize("hasAuthority('schedule:manage')")
    public void removeAbsence(UUID parishId,UUID id) {
        var p=parish(parishId,true);if(jdbc.update("DELETE FROM liturgy_absence WHERE public_id=? AND paroisse_id=?",id,p.getId())!=1) throw new ResourceNotFoundException("Indisponibilité introuvable");changed(p,"ABSENCE_REMOVED",id,"Indisponibilité retirée");
    }
}
