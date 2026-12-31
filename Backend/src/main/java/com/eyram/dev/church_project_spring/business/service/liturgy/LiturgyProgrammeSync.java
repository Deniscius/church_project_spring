package com.eyram.dev.church_project_spring.business.service.liturgy;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.business.DTO.response.ProgrammeJourResponse;
import com.eyram.dev.church_project_spring.business.service.HoraireService;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Persisted planning is a tenant programme projection. No paid intentions or receipts are moved. */
@Service
@RequiredArgsConstructor
@Transactional
public class LiturgyProgrammeSync {
    private final JdbcTemplate jdbc;
    private final HoraireService schedules;
    private final ParoisseRepository parishes;
    private final AdministrativeAuditService audit;
    private static final ZoneId ZONE=ZoneId.of("Africa/Lome");
    private record Source(UUID id,LocalDate specific,int weekday,boolean active){}
    private record Bound(UUID id,UUID source,UUID origin,LocalDate date,boolean specific,String state,LocalDateTime start,LocalDateTime end,String title,String status){}
    public static String title(ProgrammeJourResponse.Creneau slot){return slot.libelle()==null||slot.libelle().isBlank()?"Messe de "+slot.heureCelebration():slot.libelle();}
    private Map<LocalDate,List<ProgrammeJourResponse.Creneau>> days(UUID parishId,LocalDate from,LocalDate to){
        var result=new HashMap<LocalDate,List<ProgrammeJourResponse.Creneau>>();
        for(var start=from;!start.isAfter(to);start=start.plusDays(63)){
            var end=start.plusDays(62).isAfter(to)?to:start.plusDays(62);
            schedules.getProgramme(parishId,start,end).forEach(d->result.put(d.date(),d.creneaux()));
        }return result;
    }
    @EventListener
    public void changed(ProgrammeChanged change){
        var p=parishes.findByPublicIdAndStatusDelFalse(change.parishId()).orElseThrow();
        jdbc.queryForList("SELECT pg_advisory_xact_lock(?)",p.getId());
        synchronize(p.getId(),p.getPublicId(),change);
    }
    /** Called under the same parish lock as all planning writes. Creation only derives future source slots. */
    public void ensureRange(long pid,UUID parishId,String parishName,LocalDate from,LocalDate to){
        jdbc.queryForList("SELECT pg_advisory_xact_lock(?)",pid);
        synchronize(pid,parishId,new ProgrammeChanged(parishId));
        var start=from.isBefore(LocalDate.now(ZONE))?LocalDate.now(ZONE):from;if(start.isAfter(to))return;
        var slots=days(parishId,start,to);
        if(slots.values().stream().mapToInt(List::size).sum()>1000)throw new BusinessRuleException("Réduisez la période : elle contient plus de 1 000 messes.");
        // Une seule lecture des messes déjà planifiées, au lieu d'une par créneau.
        var planned=new HashSet<String>(jdbc.query("SELECT source_horaire_id,source_date FROM liturgy_event WHERE paroisse_id=? AND source_horaire_id IS NOT NULL AND source_date BETWEEN ? AND ?",(r,n)->r.getObject(1,UUID.class)+"@"+r.getObject(2,LocalDate.class),pid,start,to));
        for(var day:slots.entrySet())for(var slot:day.getValue()){
            var time=day.getKey().atTime(slot.heureCelebration());
            if(time.isBefore(LocalDateTime.now(ZONE)))continue;
            if(!planned.add(slot.horairePublicId()+"@"+day.getKey()))continue;
            // Adopt only a single exact legacy mass; ambiguous older plans remain explicitly separate.
            var legacy=jdbc.query("SELECT public_id FROM liturgy_event WHERE paroisse_id=? AND source_horaire_id IS NULL AND kind='MASS' AND starts_at=? AND status<>'CANCELLED'",(r,n)->r.getObject(1,UUID.class),pid,time);
            if(legacy.size()==1){
                jdbc.update("UPDATE liturgy_event SET source_horaire_id=?,source_date=?,source_specific=?,source_origin_id=coalesce(source_origin_id,?),source_state='SYNCED',version=version+1 WHERE public_id=? AND paroisse_id=?",slot.horairePublicId(),day.getKey(),slot.dateSpecifique(),slot.horairePublicId(),legacy.get(0),pid);
            }else jdbc.update("INSERT INTO liturgy_event(public_id,paroisse_id,title,kind,starts_at,ends_at,place,source_horaire_id,source_date,source_specific,source_origin_id,source_state) VALUES (?,?,?,'MASS',?,?,?,?,?,?,?,'SYNCED')",UUID.randomUUID(),pid,title(slot),time,time.plusHours(1),parishName,slot.horairePublicId(),day.getKey(),slot.dateSpecifique(),slot.horairePublicId());
        }
    }
    public UUID sourceForCreation(UUID parishId,LocalDateTime start){
        return schedules.getProgramme(parishId,start.toLocalDate(),start.toLocalDate()).get(0).creneaux().stream().filter(s->s.heureCelebration().equals(start.toLocalTime())).map(ProgrammeJourResponse.Creneau::horairePublicId).findFirst().orElseThrow(()->new BusinessRuleException("Cette messe doit correspondre à un créneau du programme paroissial. Modifiez d’abord les horaires."));
    }
    private void synchronize(long pid,UUID parishId,ProgrammeChanged change){
        var today=LocalDate.now(ZONE);
        var sourceRows=jdbc.query("SELECT public_id,date_specifique,jour_semaine,is_active,status_del FROM horaire WHERE paroisse_id=?",(r,n)->new Source(r.getObject(1,UUID.class),r.getObject(2,LocalDate.class),weekday(r.getString(3)),r.getBoolean(4)&&!r.getBoolean(5)),pid);
        var sourceMap=new HashMap<UUID,Source>();sourceRows.forEach(s->sourceMap.put(s.id(),s));
        var bound=jdbc.query("SELECT * FROM liturgy_event WHERE paroisse_id=? AND source_horaire_id IS NOT NULL AND source_date>=? AND starts_at>=CURRENT_TIMESTAMP AT TIME ZONE 'Africa/Lome' ORDER BY source_date,public_id",(r,n)->new Bound(r.getObject("public_id",UUID.class),r.getObject("source_horaire_id",UUID.class),r.getObject("source_origin_id",UUID.class),r.getObject("source_date",LocalDate.class),r.getBoolean("source_specific"),r.getString("source_state"),r.getTimestamp("starts_at").toLocalDateTime(),r.getTimestamp("ends_at").toLocalDateTime(),r.getString("title"),r.getString("status")),pid,today);
        var monthCache=new HashMap<YearMonth,Map<LocalDate,List<ProgrammeJourResponse.Creneau>>>();
        // Source groups can shift together. Exclude all of them from the overlap test, then compare proposed times below.
        var proposed=new LinkedHashMap<UUID,LocalDateTime[]>();
        record Plan(Bound old,UUID source,LocalDate date,ProgrammeJourResponse.Creneau slot,LocalDateTime start,LocalDateTime end){}
        var plans=new ArrayList<Plan>();
        for(var e:bound){
            UUID id=e.source();if(e.date().equals(change.date()))id=change.replacements().getOrDefault(id,id);
            var source=sourceMap.get(id);LocalDate date=e.date();
            // A reset can return to the original weekly slot without guessing by position.
            if((source==null||!source.active())&&e.origin()!=null&&!e.origin().equals(id)){
                var origin=sourceMap.get(e.origin());
                if(origin!=null&&origin.active()&&origin.specific()==null){id=origin.id();source=origin;}
            }
            if(source!=null&&source.active()){
                if(e.specific()&&source.specific()!=null)date=source.specific();
                else if(source.specific()==null)date=date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusDays(source.weekday()-1);
            }
            ProgrammeJourResponse.Creneau slot=null;
            if(source!=null&&source.active()&&!date.isBefore(today)){
                var month=YearMonth.from(date);var calendar=monthCache.computeIfAbsent(month,m->days(parishId,m.atDay(1),m.atEndOfMonth()));
                final UUID key=id;slot=calendar.getOrDefault(date,List.of()).stream().filter(s->s.horairePublicId().equals(key)).findFirst().orElse(null);
            }
            if(slot==null){removed(pid,parishId,e);continue;}
            var start=date.atTime(slot.heureCelebration());var end=start.plus(Duration.between(e.start(),e.end()));
            plans.add(new Plan(e,id,date,slot,start,end));proposed.put(e.id(),new LocalDateTime[]{start,end});
        }
        if(plans.isEmpty())return;
        var invalidTeams=new HashSet<UUID>(jdbc.query("SELECT DISTINCT a.event_id FROM liturgy_assignment a JOIN liturgy_participant p ON p.public_id=a.participant_id AND p.paroisse_id=a.paroisse_id LEFT JOIN chorale c ON c.id=p.choir_id WHERE a.paroisse_id=? AND (NOT p.active OR (p.choir_id IS NOT NULL AND (NOT c.is_active OR c.status_del)) OR NOT EXISTS(SELECT 1 FROM liturgy_participant_service s WHERE s.paroisse_id=a.paroisse_id AND s.participant_id=a.participant_id AND s.role_code=a.role_code))",(r,n)->r.getObject(1,UUID.class),pid));
        record Assigned(UUID id,LocalDateTime start,LocalDateTime end,String state){}
        var byPerson=new HashMap<UUID,List<Assigned>>();var byEvent=new HashMap<UUID,Set<UUID>>();
        jdbc.query("SELECT a.participant_id,e.public_id,e.starts_at,e.ends_at,e.source_state FROM liturgy_assignment a JOIN liturgy_event e ON e.public_id=a.event_id AND e.paroisse_id=a.paroisse_id WHERE a.paroisse_id=? AND e.status<>'CANCELLED' AND e.ends_at>CURRENT_TIMESTAMP AT TIME ZONE 'Africa/Lome'",r->{
            UUID person=r.getObject(1,UUID.class),event=r.getObject(2,UUID.class);
            byPerson.computeIfAbsent(person,k->new ArrayList<>()).add(new Assigned(event,r.getTimestamp(3).toLocalDateTime(),r.getTimestamp(4).toLocalDateTime(),r.getString(5)));
            byEvent.computeIfAbsent(event,k->new HashSet<>()).add(person);
        },pid);
        var absences=new HashMap<UUID,List<LocalDateTime[]>>();
        jdbc.query("SELECT participant_id,starts_at,ends_at FROM liturgy_absence WHERE paroisse_id=? AND ends_at>CURRENT_TIMESTAMP AT TIME ZONE 'Africa/Lome'",r->{absences.computeIfAbsent(r.getObject(1,UUID.class),k->new ArrayList<>()).add(new LocalDateTime[]{r.getTimestamp(2).toLocalDateTime(),r.getTimestamp(3).toLocalDateTime()});},pid);
        var occurrenceOwners=new HashMap<String,UUID>();
        jdbc.query("SELECT public_id,source_horaire_id,source_date FROM liturgy_event WHERE paroisse_id=? AND source_horaire_id IS NOT NULL AND source_date>=?",r->{occurrenceOwners.put(r.getObject(2,UUID.class)+"@"+r.getObject(3,LocalDate.class),r.getObject(1,UUID.class));},pid,today);
        for(var plan:plans){
            var e=plan.old();boolean moved=!e.start().equals(plan.start())||!e.end().equals(plan.end());
            var owner=occurrenceOwners.get(plan.source()+"@"+plan.date());
            if(owner!=null&&!owner.equals(e.id())){removed(pid,parishId,e);continue;}
            boolean conflict=invalidTeams.contains(e.id());
            for(var person:byEvent.getOrDefault(e.id(),Set.of())){
                for(var absence:absences.getOrDefault(person,List.of()))if(absence[0].isBefore(plan.end())&&absence[1].isAfter(plan.start()))conflict=true;
                for(var other:byPerson.getOrDefault(person,List.of())){
                    if(other.id().equals(e.id())||(other.state().equals("REMOVED")&&!proposed.containsKey(other.id())))continue;
                    var pair=proposed.get(other.id());var start=pair==null?other.start():pair[0];var end=pair==null?other.end():pair[1];
                    if(start.isBefore(plan.end())&&end.isAfter(plan.start()))conflict=true;
                }
            }
            String state=conflict?"REVIEW":"SYNCED";
            String status=e.status().equals("CANCELLED")?"CANCELLED":moved||conflict||e.state().equals("REMOVED")?"DRAFT":e.status();
            if(moved||!e.title().equals(title(plan.slot()))||!e.source().equals(plan.source())||!e.state().equals(state)||!e.status().equals(status)){
                jdbc.update("UPDATE liturgy_event SET source_horaire_id=?,source_date=?,source_specific=?,source_origin_id=?,source_state=?,starts_at=?,ends_at=?,title=?,status=?,version=version+1 WHERE public_id=? AND paroisse_id=?",plan.source(),plan.date(),plan.slot().dateSpecifique(),!plan.slot().dateSpecifique()?plan.source():e.origin()==null?e.source():e.origin(),state,plan.start(),plan.end(),title(plan.slot()),status,e.id(),pid);
                if(!e.start().equals(plan.start()))askAgain(jdbc,pid,e.id());
                occurrenceOwners.remove(e.source()+"@"+e.date());occurrenceOwners.put(plan.source()+"@"+plan.date(),e.id());
                audit.record("LITURGY_PROGRAMME_SYNC","LITURGY",e.id(),parishId,"Créneau actualisé ; équipe conservée ; état="+state);
            }
        }
    }
    /** Un oui donné pour une autre heure ne vaut plus. */
    static void askAgain(JdbcTemplate jdbc,long pid,UUID event){
        jdbc.update("UPDATE liturgy_assignment SET answer='PENDING',answered_at=NULL,answered_by=NULL WHERE event_id=? AND paroisse_id=? AND answer<>'PENDING'",event,pid);
    }
    private void removed(long pid,UUID parishId,Bound e){
        if(e.state().equals("REMOVED"))return;
        jdbc.update("UPDATE liturgy_event SET source_state='REMOVED',status=CASE WHEN status='CANCELLED' THEN status ELSE 'DRAFT' END,version=version+1 WHERE public_id=? AND paroisse_id=?",e.id(),pid);
        audit.record("LITURGY_PROGRAMME_REMOVED","LITURGY",e.id(),parishId,"Créneau retiré du programme ; équipe et historique conservés");
    }
    private static int weekday(String day){return switch(day){case "LUNDI"->1;case "MARDI"->2;case "MERCREDI"->3;case "JEUDI"->4;case "VENDREDI"->5;case "SAMEDI"->6;case "DIMANCHE"->7;default->throw new IllegalArgumentException("Jour inconnu");};}
}
