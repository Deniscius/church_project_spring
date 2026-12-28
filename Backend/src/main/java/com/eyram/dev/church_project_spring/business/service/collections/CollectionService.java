package com.eyram.dev.church_project_spring.business.service.collections;

import static com.eyram.dev.church_project_spring.business.service.collections.CollectionModels.*;
import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.utils.SecurityUtils;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.MessageDigest;
import java.sql.*;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
@Transactional
@PreAuthorize("hasAuthority('collection:read')")
public class CollectionService {
    private final JdbcTemplate jdbc;
    private final ParoisseRepository parishes;
    private final TenantAccessService access;
    private final AdministrativeAuditService audit;
    private final ObjectMapper json;
    private static final long MAX_TOTAL=1000000000000L;
    /**
     * Au départ : la quête d'offertoire. Le premier dimanche du mois, la quête impérée la remplace,
     * puis viennent les natifs de chaque jour de la semaine et la quête de remerciement.
     */
    private static final List<Category> DEFAULTS=defaults();
    private static List<Category> defaults(){
        var list=new ArrayList<Category>();
        list.add(new Category("FIRST","Quête d’offertoire",Moment.OTHER_DAYS,true));
        list.add(new Category("IMPEREE","Quête impérée",Moment.FIRST_SUNDAY,true));
        String[] days={"lundi","mardi","mercredi","jeudi","vendredi","samedi","dimanche"};
        for(int i=0;i<days.length;i++)list.add(new Category("NATIVE_"+(i+1),"Natifs du "+days[i],Moment.FIRST_SUNDAY,true));
        list.add(new Category("THANKS","Quête de remerciement",Moment.FIRST_SUNDAY,true));
        return List.copyOf(list);
    }
    private Paroisse parish(UUID id,boolean write){
        var p=parishes.findByPublicIdAndStatusDelFalse(id).orElseThrow(()->new ResourceNotFoundException("Paroisse introuvable"));
        access.checkParoisseAccess(p);
        if(write)jdbc.queryForList("SELECT pg_advisory_xact_lock(?)",p.getId());
        return p;
    }
    private UUID actor(){return SecurityUtils.getCurrentUserPublicId();}
    private void log(Paroisse p,String action,UUID id,String message){audit.record("COLLECTION_"+action,"COLLECTION",id,p.getPublicId(),message);}
    private record Placed(Category category,int position) {}
    private List<Placed> placed(long pid){return jdbc.query("SELECT code,label,moment,active,position FROM parish_collection_category WHERE paroisse_id=?",(r,n)->new Placed(new Category(r.getString(1),r.getString(2),Moment.valueOf(r.getString(3)),r.getBoolean(4)),r.getInt(5)),pid);}
    private List<Category> stored(long pid){return placed(pid).stream().map(Placed::category).toList();}
    /** Les quêtes de la paroisse, retirées comprises, complétées par celles proposées au départ. */
    private List<Category> categories(long pid){
        var all=new ArrayList<>(placed(pid));var known=all.stream().map(p->p.category().code()).toList();
        for(int i=0;i<DEFAULTS.size();i++)if(!known.contains(DEFAULTS.get(i).code()))all.add(new Placed(DEFAULTS.get(i),10+i));
        return all.stream().sorted(Comparator.comparingInt(Placed::position).thenComparing(p->p.category().label())).map(Placed::category).toList();
    }
    private void defaults(long pid){for(int i=0;i<DEFAULTS.size();i++){var c=DEFAULTS.get(i);jdbc.update("INSERT INTO parish_collection_category(paroisse_id,code,label,moment,position) VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING",pid,c.code(),c.label(),c.moment().name(),10+i);}}
    private void open(long pid,LocalDate date){
        if(jdbc.queryForObject("SELECT count(*) FROM parish_collection_closure WHERE paroisse_id=? AND month=?",Long.class,pid,date.withDayOfMonth(1))>0)throw new BusinessRuleException("Ce mois est clôturé. Une correction doit être comptabilisée dans un mois ouvert.");
    }
    private Entry map(ResultSet r,Map<UUID,List<Line>> lines)throws SQLException{
        UUID id=r.getObject("public_id",UUID.class);var list=List.copyOf(lines.getOrDefault(id,List.of()));
        boolean complete=!list.isEmpty()&&list.stream().allMatch(l->l.amount()!=null);
        Long total=complete?list.stream().mapToLong(Line::amount).sum():null;
        return new Entry(id,r.getObject("operation_id",UUID.class),r.getDate("collected_on").toLocalDate(),r.getString("title"),r.getObject("declared_total",Long.class),r.getString("status"),r.getObject("reversal_of",UUID.class),r.getString("reason"),r.getLong("version"),r.getObject("created_by",UUID.class),r.getObject("prepared_by",UUID.class),r.getObject("submitted_by",UUID.class),r.getObject("validated_by",UUID.class),list,total,complete);
    }
    private List<Line> lines(long pid,UUID id){return jdbc.query("SELECT * FROM parish_collection_line WHERE paroisse_id=? AND collection_id=? ORDER BY position",(r,n)->new Line(r.getString("category_code"),r.getObject("amount",Long.class),r.getObject("event_id",UUID.class),r.getObject("celebration_time",LocalTime.class),r.getString("place")),pid,id);}
    private Entry require(long pid,UUID id,Long version){
        var found=jdbc.query("SELECT * FROM parish_collection WHERE paroisse_id=? AND public_id=?",(r,n)->map(r,Map.of(id,lines(pid,id))),pid,id);
        if(found.isEmpty())throw new ResourceNotFoundException("Comptage introuvable");var e=found.get(0);
        if(version!=null&&e.version()!=version)throw new BusinessRuleException("Ce comptage a changé. Actualisez avant de réessayer.");return e;
    }
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Page page(UUID parishId,LocalDate month,int page,int size){
        if(month==null||page<0||page>100000||size<1||size>100)throw new BusinessRuleException("Pagination incorrecte.");
        var p=parish(parishId,false);var from=month.withDayOfMonth(1);var to=from.plusMonths(1);
        long total=jdbc.queryForObject("SELECT count(*) FROM parish_collection WHERE paroisse_id=? AND collected_on>=? AND collected_on<?",Long.class,p.getId(),from,to);
        var entries=jdbc.query("SELECT * FROM parish_collection WHERE paroisse_id=? AND collected_on>=? AND collected_on<? ORDER BY collected_on DESC,created_at DESC,public_id LIMIT ? OFFSET ?",(r,n)->map(r,Map.of()),p.getId(),from,to,size,(long)page*size);
        // One bounded batch query for the current page, avoiding one query per collection.
        var all=new HashMap<UUID,List<Line>>();
        if(!entries.isEmpty()){
            var ids=entries.stream().map(Entry::id).toList();String marks=String.join(",",Collections.nCopies(ids.size(),"?"));
            var args=new ArrayList<Object>();args.add(p.getId());args.addAll(ids);
            jdbc.query("SELECT * FROM parish_collection_line WHERE paroisse_id=? AND collection_id IN ("+marks+") ORDER BY collection_id,position",r->{all.computeIfAbsent(r.getObject("collection_id",UUID.class),k->new ArrayList<>()).add(new Line(r.getString("category_code"),r.getObject("amount",Long.class),r.getObject("event_id",UUID.class),r.getObject("celebration_time",LocalTime.class),r.getString("place")));},args.toArray());
        }
        var populated=entries.stream().map(e->{var ls=List.copyOf(all.getOrDefault(e.id(),List.of()));boolean complete=!ls.isEmpty()&&ls.stream().allMatch(l->l.amount()!=null);Long computed=complete?ls.stream().mapToLong(Line::amount).sum():null;return new Entry(e.id(),e.operationId(),e.collectedOn(),e.title(),e.declaredTotal(),e.status(),e.reversalOf(),e.reason(),e.version(),e.createdBy(),e.preparedBy(),e.submittedBy(),e.validatedBy(),ls,computed,complete);}).toList();
        return new Page(populated,total,categories(p.getId()),jdbc.queryForObject("SELECT count(*) FROM parish_collection_closure WHERE paroisse_id=? AND month=?",Long.class,p.getId(),from)>0,page,size);
    }
    private String hash(Object input){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(input)));}catch(Exception e){throw new IllegalStateException(e);}}
    private UUID replay(long pid,UUID op,String hash){
        var prior=jdbc.queryForList("SELECT public_id,request_hash,created_by FROM parish_collection WHERE paroisse_id=? AND operation_id=?",pid,op);
        if(prior.isEmpty())return null;var row=prior.get(0);
        if(!hash.equals(row.get("request_hash"))||!actor().equals(row.get("created_by")))throw new BusinessRuleException("Cet identifiant d’opération a déjà été utilisé pour un autre comptage.");return (UUID)row.get("public_id");
    }
    private void validateLines(long pid,Draft input){
        if(input.lines().size()>100)throw new BusinessRuleException("Limite de 100 lignes par comptage.");
        var allowed=categories(pid).stream().map(Category::code).toList();long sum=0;
        for(var l:input.lines()){
            if(!allowed.contains(l.categoryCode()))throw new BusinessRuleException("Catégorie inconnue.");
            if(l.amount()!=null){if(l.amount()<0||l.amount()>MAX_TOTAL)throw new BusinessRuleException("Montant incorrect.");sum=Math.addExact(sum,l.amount());}
            if(l.eventId()!=null&&jdbc.queryForObject("SELECT count(*) FROM liturgy_event WHERE public_id=? AND paroisse_id=? AND starts_at::date=? AND status<>'CANCELLED'",Long.class,l.eventId(),pid,input.collectedOn())!=1)throw new BusinessRuleException("La célébration ne correspond pas à la paroisse ou à la date.");
        }
        if(sum>MAX_TOTAL)throw new BusinessRuleException("Total du comptage trop élevé.");
    }
    private void insertLines(long pid,UUID id,List<Line> lines){int index=0;for(var l:lines)jdbc.update("INSERT INTO parish_collection_line(collection_id,paroisse_id,position,category_code,amount,event_id,celebration_time,place) VALUES (?,?,?,?,?,?,?,?)",id,pid,index++,l.categoryCode(),l.amount(),l.eventId(),l.celebrationTime(),l.place().trim());}
    @PreAuthorize("hasAuthority('collection:write')")
    public UUID create(UUID parishId,Draft input){
        var p=parish(parishId,true);String hash=hash(input);UUID prior=replay(p.getId(),input.operationId(),hash);if(prior!=null)return prior;
        if(input.version()!=0)throw new BusinessRuleException("Une création commence à la version zéro.");open(p.getId(),input.collectedOn());defaults(p.getId());validateLines(p.getId(),input);
        var id=UUID.randomUUID();jdbc.update("INSERT INTO parish_collection(public_id,paroisse_id,operation_id,request_hash,collected_on,title,declared_total,created_by,prepared_by) VALUES (?,?,?,?,?,?,?,?,?)",id,p.getId(),input.operationId(),hash,input.collectedOn(),input.title().trim(),input.declaredTotal(),actor(),actor());
        insertLines(p.getId(),id,input.lines());log(p,"CREATED",id,"Comptage créé en brouillon");return id;
    }
    @PreAuthorize("hasAuthority('collection:write')")
    public void update(UUID parishId,UUID id,Draft input){
        var p=parish(parishId,true);var e=require(p.getId(),id,input.version());open(p.getId(),e.collectedOn());open(p.getId(),input.collectedOn());
        if(!e.status().equals("DRAFT")||e.reversalOf()!=null)throw new BusinessRuleException("Seul un comptage ordinaire en brouillon peut être modifié.");
        if(!e.operationId().equals(input.operationId()))throw new BusinessRuleException("Identifiant d’opération incorrect.");validateLines(p.getId(),input);
        jdbc.update("DELETE FROM parish_collection_line WHERE paroisse_id=? AND collection_id=?",p.getId(),id);insertLines(p.getId(),id,input.lines());
        jdbc.update("UPDATE parish_collection SET collected_on=?,title=?,declared_total=?,prepared_by=?,version=version+1 WHERE public_id=? AND paroisse_id=?",input.collectedOn(),input.title().trim(),input.declaredTotal(),actor(),id,p.getId());log(p,"UPDATED",id,"Brouillon révisé");
    }
    private void reconciled(long pid,Entry e){
        for(var line:e.lines())if(line.eventId()!=null&&jdbc.queryForObject("SELECT count(*) FROM liturgy_event WHERE public_id=? AND paroisse_id=? AND starts_at::date=? AND status<>'CANCELLED' AND source_state<>'REMOVED'",Long.class,line.eventId(),pid,e.collectedOn())!=1)throw new BusinessRuleException("Une célébration liée a changé. Actualisez le comptage avant de le soumettre.");
        if(!e.complete()||e.declaredTotal()==null||!Objects.equals(e.computedTotal(),e.declaredTotal()))throw new BusinessRuleException("Le total du comptage physique doit correspondre aux lignes, toutes renseignées.");
        if(e.collectedOn().isAfter(LocalDate.now(ZoneId.of("Africa/Lome"))))throw new BusinessRuleException("Une recette future ne peut pas être soumise.");
    }
    @PreAuthorize("hasAuthority('collection:write')")
    public void submit(UUID parishId,UUID id,Decision d){
        var p=parish(parishId,true);var e=require(p.getId(),id,d.version());open(p.getId(),e.collectedOn());if(!e.status().equals("DRAFT"))throw new BusinessRuleException("Le comptage doit être en brouillon.");reconciled(p.getId(),e);
        jdbc.update("UPDATE parish_collection SET status='SUBMITTED',submitted_by=?,reason=?,version=version+1 WHERE public_id=? AND paroisse_id=?",actor(),d.reason().trim(),id,p.getId());log(p,"SUBMITTED",id,"Comptage soumis au contrôle");
    }
    @PreAuthorize("hasAuthority('collection:validate')")
    public void validate(UUID parishId,UUID id,Decision d){
        var p=parish(parishId,true);var e=require(p.getId(),id,d.version());open(p.getId(),e.collectedOn());if(!e.status().equals("SUBMITTED"))throw new BusinessRuleException("Soumettez le comptage avant validation.");
        if(actor().equals(e.createdBy())||actor().equals(e.preparedBy())||actor().equals(e.submittedBy()))throw new BusinessRuleException("La validation doit être effectuée par une autre personne.");reconciled(p.getId(),e);
        jdbc.update("UPDATE parish_collection SET status='VALIDATED',validated_by=?,validated_at=now(),reason=?,version=version+1 WHERE public_id=? AND paroisse_id=?",actor(),d.reason().trim(),id,p.getId());log(p,"VALIDATED",id,"Comptage rapproché et validé");
    }
    @PreAuthorize("hasAuthority('collection:validate')")
    public void returnDraft(UUID parishId,UUID id,Decision d){
        var p=parish(parishId,true);var e=require(p.getId(),id,d.version());open(p.getId(),e.collectedOn());if(!e.status().equals("SUBMITTED")||e.reversalOf()!=null)throw new BusinessRuleException("Seul un comptage ordinaire soumis peut être renvoyé en brouillon.");
        jdbc.update("UPDATE parish_collection SET status='DRAFT',submitted_by=NULL,reason=?,version=version+1 WHERE public_id=? AND paroisse_id=?",d.reason().trim(),id,p.getId());log(p,"RETURNED",id,d.reason());
    }
    @PreAuthorize("hasAuthority('collection:write')")
    public void cancel(UUID parishId,UUID id,Decision d){
        var p=parish(parishId,true);var e=require(p.getId(),id,d.version());open(p.getId(),e.collectedOn());if(Set.of("VALIDATED","CANCELLED").contains(e.status()))throw new BusinessRuleException("Une recette finalisée est conservée ; utilisez une contre-écriture.");
        jdbc.update("UPDATE parish_collection SET status='CANCELLED',reason=?,version=version+1 WHERE public_id=? AND paroisse_id=?",d.reason().trim(),id,p.getId());log(p,"CANCELLED",id,d.reason());
    }
    @PreAuthorize("hasAuthority('collection:write')")
    public UUID reverse(UUID parishId,UUID originalId,Reversal input){
        var p=parish(parishId,true);String fingerprint=hash(List.of(originalId,input));UUID prior=replay(p.getId(),input.operationId(),fingerprint);if(prior!=null)return prior;
        var e=require(p.getId(),originalId,null);open(p.getId(),input.postedOn());
        if(!e.status().equals("VALIDATED")||e.reversalOf()!=null||input.postedOn().isBefore(e.collectedOn())||input.postedOn().isAfter(LocalDate.now(ZoneId.of("Africa/Lome"))))throw new BusinessRuleException("Contre-écriture impossible pour ce comptage ou cette date.");
        if(jdbc.queryForObject("SELECT count(*) FROM parish_collection WHERE paroisse_id=? AND reversal_of=? AND status<>'CANCELLED'",Long.class,p.getId(),originalId)>0)throw new BusinessRuleException("Une contre-écriture existe déjà.");
        var id=UUID.randomUUID();jdbc.update("INSERT INTO parish_collection(public_id,paroisse_id,operation_id,request_hash,collected_on,title,declared_total,reversal_of,reason,created_by,prepared_by) VALUES (?,?,?,?,?,'Contre-écriture',?,?,?,?,?)",id,p.getId(),input.operationId(),fingerprint,input.postedOn(),-e.computedTotal(),originalId,input.reason().trim(),actor(),actor());
        insertLines(p.getId(),id,e.lines().stream().map(l->new Line(l.categoryCode(),-l.amount(),null,l.celebrationTime(),l.place())).toList());
        jdbc.update("UPDATE parish_collection SET status='SUBMITTED',submitted_by=?,version=1 WHERE public_id=? AND paroisse_id=?",actor(),id,p.getId());log(p,"REVERSED",id,"Contre-écriture soumise ; origine="+originalId);return id;
    }
    @PreAuthorize("hasAuthority('collection:write')")
    public void category(UUID parishId,Category c){categories(parishId,List.of(c));}
    @PreAuthorize("hasAuthority('collection:write')")
    public List<Category> categories(UUID parishId,List<Category> changes){
        var p=parish(parishId,true);defaults(p.getId());
        for(var change:changes)save(p.getId(),change);
        var names=new HashSet<String>();
        for(var c:stored(p.getId()))if(c.active()&&!names.add(c.label().toLowerCase(Locale.FRENCH)))throw new BusinessRuleException("Vous avez déjà une quête nommée « "+c.label()+" ».");
        if(names.size()>60)throw new BusinessRuleException("Limite de 60 quêtes. Retirez celles qui ne servent plus.");
        for(var change:changes)log(p,"CATEGORY_CHANGED",parishId,"Quête "+change.code());
        return categories(p.getId());
    }
    private void save(long pid,Category change){
        String label=change.label().trim();var all=stored(pid);
        var current=all.stream().filter(c->c.code().equals(change.code())).findFirst().orElse(null);
        boolean active=change.active()==null||change.active();
        if(current==null){
            // Une quête retirée puis ajoutée de nouveau reprend sa place et son historique.
            var before=all.stream().filter(c->!c.active()&&c.label().equalsIgnoreCase(label)).findFirst().orElse(null);
            var moment=change.moment()==null?Moment.ON_DEMAND:change.moment();
            if(before!=null)set(pid,before.code(),before.label(),moment,active);
            else insert(pid,change.code(),label,moment,active);
            return;
        }
        var moment=change.moment()==null?current.moment():change.moment();
        var before=all.stream().filter(c->!c.active()&&!c.code().equals(current.code())&&c.label().equalsIgnoreCase(label)).findFirst().orElse(null);
        if(label.equals(current.label())||before==null&&!used(pid,current.code())){set(pid,current.code(),label,moment,active);return;}
        // Déjà comptée et validée : l'ancien nom reste dans l'historique, le nouveau sert à partir d'aujourd'hui.
        set(pid,current.code(),current.label(),current.moment(),false);
        String code=before!=null?before.code():"C_"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT);
        if(before!=null)set(pid,code,before.label(),moment,active);else insert(pid,code,label,moment,active);
        jdbc.update("UPDATE parish_collection_category SET position=(SELECT position FROM parish_collection_category WHERE paroisse_id=? AND code=?) WHERE paroisse_id=? AND code=?",pid,current.code(),pid,code);
    }
    private boolean used(long pid,String code){return jdbc.queryForObject("SELECT count(*) FROM parish_collection_line l JOIN parish_collection h ON h.public_id=l.collection_id AND h.paroisse_id=l.paroisse_id WHERE l.paroisse_id=? AND l.category_code=? AND h.status='VALIDATED'",Long.class,pid,code)>0;}
    private void set(long pid,String code,String label,Moment moment,boolean active){jdbc.update("UPDATE parish_collection_category SET label=?,moment=?,active=? WHERE paroisse_id=? AND code=?",label,moment.name(),active,pid,code);}
    private void insert(long pid,String code,String label,Moment moment,boolean active){jdbc.update("INSERT INTO parish_collection_category(paroisse_id,code,label,moment,active,position) VALUES (?,?,?,?,?,(SELECT greatest(100,coalesce(max(position),0)+1) FROM parish_collection_category WHERE paroisse_id=?))",pid,code,label,moment.name(),active,pid);}
    @PreAuthorize("hasAuthority('collection:close')")
    public void close(UUID parishId,LocalDate month){
        var p=parish(parishId,true);var first=month.withDayOfMonth(1);if(!first.isBefore(LocalDate.now(ZoneId.of("Africa/Lome")).withDayOfMonth(1)))throw new BusinessRuleException("Seuls les mois terminés peuvent être clôturés.");
        if(jdbc.queryForObject("SELECT count(*) FROM parish_collection WHERE paroisse_id=? AND collected_on>=? AND collected_on<? AND status IN ('DRAFT','SUBMITTED')",Long.class,p.getId(),first,first.plusMonths(1))>0)throw new BusinessRuleException("Validez ou annulez d’abord les comptages en attente.");
        jdbc.update("INSERT INTO parish_collection_closure(paroisse_id,month,closed_by) VALUES (?,?,?) ON CONFLICT DO NOTHING",p.getId(),first,actor());log(p,"MONTH_CLOSED",parishId,"Clôture "+first);
    }
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Report report(UUID parishId,LocalDate from,LocalDate to){
        if(from==null||to==null||to.isBefore(from)||to.isAfter(from.plusDays(365)))throw new BusinessRuleException("Choisissez une période d’un an maximum.");var p=parish(parishId,false);
        var rows=jdbc.query("SELECT to_char(c.collected_on,'YYYY-MM') AS report_month,k.label,l.celebration_time,l.place,sum(l.amount)::bigint total FROM parish_collection c JOIN parish_collection_line l ON l.collection_id=c.public_id AND l.paroisse_id=c.paroisse_id JOIN parish_collection_category k ON k.paroisse_id=l.paroisse_id AND k.code=l.category_code WHERE c.paroisse_id=? AND c.collected_on>=? AND c.collected_on<=? AND c.status='VALIDATED' GROUP BY report_month,k.code,k.label,l.celebration_time,l.place ORDER BY report_month,k.label,l.celebration_time,l.place LIMIT 10001",(r,n)->new ReportRow(r.getString("report_month"),r.getString("label"),r.getObject("celebration_time",LocalTime.class),r.getString("place"),r.getLong("total")),p.getId(),from,to);
        if(rows.size()>10000)throw new BusinessRuleException("Rapport trop volumineux : réduisez la période.");
        long draft=jdbc.queryForObject("SELECT count(*) FROM parish_collection WHERE paroisse_id=? AND collected_on>=? AND collected_on<=? AND status='DRAFT'",Long.class,p.getId(),from,to),submitted=jdbc.queryForObject("SELECT count(*) FROM parish_collection WHERE paroisse_id=? AND collected_on>=? AND collected_on<=? AND status='SUBMITTED'",Long.class,p.getId(),from,to);
        return new Report(rows,rows.stream().mapToLong(ReportRow::total).sum(),draft,submitted,"XOF");
    }
}
