package com.eyram.dev.church_project_spring.business.service.liturgy;

import static com.eyram.dev.church_project_spring.business.service.liturgy.ClergyModels.*;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.business.config.CacheConfig;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.enums.UserRole;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseAccessRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.business.security.Permission;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Le curé et ses collaborateurs directs : qui sert la paroisse, depuis quand et jusqu'à quand. */
@Service
@RequiredArgsConstructor
@Transactional
public class ClergyService {
    private static final ZoneId ZONE = ZoneId.of("Africa/Lome");

    private final JdbcTemplate jdbc;
    private final LiturgyService liturgy;
    private final ParoisseRepository parishes;
    private final ParoisseAccessRepository accesses;
    private final UserRepository users;
    private final TenantAccessService access;
    private final AdministrativeAuditService audit;

    private record Row(UUID id, String name, Duty duty, LocalDate startedOn, LocalDate endedOn, long version, UUID participantId, UUID userId) {}

    private static Row row(ResultSet r, int n) throws SQLException {
        return new Row(r.getObject("public_id", UUID.class), r.getString("name"), Duty.valueOf(r.getString("duty")),
                r.getObject("started_on", LocalDate.class), r.getObject("ended_on", LocalDate.class), r.getLong("version"),
                r.getObject("participant_id", UUID.class), r.getObject("user_public_id", UUID.class));
    }

    private Paroisse parish(UUID id, boolean write) {
        var parish = parishes.findByPublicIdAndStatusDelFalse(id).orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        access.checkParoisseAccess(parish);
        if (!parish.isLiturgyFollowUp()) throw new ResourceNotFoundException(LiturgyService.CLOSED);
        // Même verrou que les équipes : une nomination et une équipe ne se contredisent jamais.
        if (write) jdbc.queryForList("SELECT pg_advisory_xact_lock(?)", parish.getId());
        return parish;
    }

    private Row require(long pid, UUID id, long version) {
        var found = jdbc.query("SELECT * FROM clergy_member WHERE public_id=? AND paroisse_id=? FOR UPDATE", ClergyService::row, id, pid);
        if (found.isEmpty()) throw new ResourceNotFoundException("Cette personne n’est plus dans la liste.");
        if (found.get(0).version() != version) throw new BusinessRuleException("Cette fiche a changé. Actualisez la page avant de réessayer.");
        return found.get(0);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('schedule:read')")
    public Clergy list(UUID parishId) {
        var parish = parish(parishId, false);
        long pid = parish.getId();
        var now = LocalDateTime.now(ZONE);
        var masses = new HashMap<UUID, List<LocalDateTime>>();
        jdbc.query("SELECT a.participant_id,e.starts_at FROM liturgy_assignment a JOIN liturgy_event e ON e.public_id=a.event_id AND e.paroisse_id=a.paroisse_id"
                + " WHERE a.paroisse_id=? AND a.role_code='CELEBRANT' AND a.answer<>'UNAVAILABLE' AND e.status<>'CANCELLED' AND e.source_state<>'REMOVED' AND e.starts_at>=? AND e.starts_at<? ORDER BY e.starts_at",
                r -> { masses.computeIfAbsent(r.getObject(1, UUID.class), k -> new ArrayList<>()).add(r.getTimestamp(2).toLocalDateTime()); }, pid, now, now.toLocalDate().plusDays(8).atStartOfDay());
        var reassign = new HashMap<UUID, Integer>();
        jdbc.query("SELECT a.participant_id,count(DISTINCT e.public_id) FROM liturgy_assignment a JOIN liturgy_event e ON e.public_id=a.event_id AND e.paroisse_id=a.paroisse_id"
                + " WHERE a.paroisse_id=? AND a.answer='UNAVAILABLE' AND e.status<>'CANCELLED' AND e.source_state<>'REMOVED' AND e.starts_at>=? GROUP BY a.participant_id",
                r -> { reassign.put(r.getObject(1, UUID.class), r.getInt(2)); }, pid, now);
        var absent = new HashMap<UUID, LocalDateTime>();
        jdbc.query("SELECT participant_id,max(ends_at) FROM liturgy_absence WHERE paroisse_id=? AND starts_at<=? AND ends_at>? GROUP BY participant_id",
                r -> { absent.put(r.getObject(1, UUID.class), r.getTimestamp(2).toLocalDateTime()); }, pid, now, now);
        var accounts = accounts(parish);
        var rows = jdbc.query("SELECT * FROM clergy_member WHERE paroisse_id=? ORDER BY started_on DESC NULLS LAST,name LIMIT 500", ClergyService::row, pid);
        var members = rows.stream().map(m -> {
            var account = m.userId() == null ? null : accounts.get(m.userId());
            return new Member(m.id(), m.name(), m.duty(), m.startedOn(), m.endedOn(), m.version(), m.participantId(),
                    account == null ? null : m.userId(), account == null ? null : account.getStageFin(),
                    absent.get(m.participantId()), masses.getOrDefault(m.participantId(), List.of()), reassign.getOrDefault(m.participantId(), 0));
        }).sorted(Comparator.comparing(Member::duty)).toList();
        boolean visible = Boolean.TRUE.equals(jdbc.queryForObject("SELECT clergy_visible FROM paroisse WHERE id=?", Boolean.class, pid));
        return new Clergy(visible, members, suggestions(pid, rows, accounts.values()));
    }

    private Map<UUID, User> accounts(Paroisse parish) {
        return accesses.findByParoisseAndStatusDelFalse(parish).stream().filter(a -> Boolean.TRUE.equals(a.getActive())).map(a -> a.getUser())
                .filter(u -> !Boolean.TRUE.equals(u.getStatusDel()) && (u.getRole() == UserRole.CURE || u.getRole() == UserRole.VICAIRE))
                .collect(Collectors.toMap(User::getPublicId, u -> u, (a, b) -> a, LinkedHashMap::new));
    }

    private List<Suggestion> suggestions(long pid, List<Row> rows, Collection<User> accounts) {
        var known = rows.stream().map(m -> plain(m.name())).collect(Collectors.toSet());
        var linked = rows.stream().map(Row::userId).filter(Objects::nonNull).collect(Collectors.toSet());
        var result = new ArrayList<Suggestion>();
        for (var user : accounts) {
            String name = "Père " + (Objects.toString(user.getPrenom(), "") + " " + Objects.toString(user.getNom(), "")).trim();
            if (!linked.contains(user.getPublicId()) && known.add(plain(name))) {
                result.add(new Suggestion(name, user.getRole() == UserRole.CURE ? Duty.CURE : Duty.VICAIRE, user.getPublicId()));
            }
        }
        for (var name : jdbc.queryForList("SELECT name FROM liturgy_participant p WHERE paroisse_id=? AND kind='PRIEST' AND active AND NOT EXISTS(SELECT 1 FROM clergy_member m WHERE m.participant_id=p.public_id) ORDER BY name LIMIT 20", String.class, pid)) {
            if (known.add(plain(name))) result.add(new Suggestion(name, Duty.PRETRE, null));
        }
        return result;
    }

    /** Nom sans titre, accent ni ordre des mots : « Père Jean Koffi » et « KOFFI Jean » désignent la même personne. */
    private static String plain(String name) {
        return Arrays.stream(java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.FRENCH).split("[^a-z]+"))
                .filter(w -> !w.isEmpty() && !Set.of("pere", "p", "abbe", "rp", "mgr", "frere").contains(w)).sorted().collect(Collectors.joining(" "));
    }

    private void checkDates(LocalDate from, LocalDate to) {
        var today = LocalDate.now(ZONE);
        if (from != null && to != null && to.isBefore(from)) throw new BusinessRuleException("Le départ doit suivre l’arrivée.");
        if ((from != null && from.isAfter(today.plusYears(2))) || (to != null && to.isAfter(today.plusYears(2)))) throw new BusinessRuleException("Choisissez une date dans les deux prochaines années.");
    }

    private void checkOneCure(long pid, UUID self, Duty duty, LocalDate from, LocalDate to) {
        if (duty != Duty.CURE) return;
        var others = jdbc.queryForList("SELECT name FROM clergy_member WHERE paroisse_id=? AND duty='CURE' AND public_id<>? AND coalesce(started_on,'-infinity')<=coalesce(?::date,'infinity') AND coalesce(ended_on,'infinity')>=coalesce(?::date,'-infinity') LIMIT 1",
                String.class, pid, self, to, from);
        if (!others.isEmpty()) throw new BusinessRuleException(others.get(0) + " est curé à cette date. Notez d’abord sa nouvelle nomination.");
    }

    private UUID checkedAccount(Paroisse parish, UUID self, UUID userId) {
        if (userId == null) return null;
        if (!accounts(parish).containsKey(userId)) throw new BusinessRuleException("Ce compte n’est pas celui d’un prêtre de la paroisse.");
        if (jdbc.queryForObject("SELECT count(*) FROM clergy_member WHERE paroisse_id=? AND user_public_id=? AND public_id<>? AND (ended_on IS NULL OR ended_on>=?)", Long.class, parish.getId(), userId, self, LocalDate.now(ZONE)) > 0) {
            throw new BusinessRuleException("Ce compte appartient déjà à une autre personne de la liste.");
        }
        return userId;
    }

    /** Un prêtre doit pouvoir être choisi comme célébrant : on reprend sa fiche si elle existe, sinon on la crée. */
    private UUID celebrant(UUID parishId, long pid, String name, Duty duty) {
        if (!duty.celebrates()) return null;
        record Known(UUID id, String name) {}
        return jdbc.query("SELECT public_id,name FROM liturgy_participant p WHERE paroisse_id=? AND kind='PRIEST' AND active AND NOT EXISTS(SELECT 1 FROM clergy_member m WHERE m.participant_id=p.public_id AND m.ended_on IS NULL)",
                        (r, n) -> new Known(r.getObject(1, UUID.class), r.getString(2)), pid).stream()
                .filter(k -> plain(k.name()).equals(plain(name))).map(Known::id).findFirst()
                .orElseGet(() -> liturgy.participant(parishId, new LiturgyModels.ParticipantInput(name, LiturgyModels.ParticipantKind.PRIEST, null)));
    }

    private UUID insert(Paroisse parish, String name, Duty duty, LocalDate from, LocalDate to, UUID userId) {
        var id = UUID.randomUUID();
        checkDates(from, to);
        checkOneCure(parish.getId(), id, duty, from, to);
        var account = checkedAccount(parish, id, userId);
        jdbc.update("INSERT INTO clergy_member(public_id,paroisse_id,name,duty,started_on,ended_on,participant_id,user_public_id) VALUES (?,?,?,?,?,?,?,?)",
                id, parish.getId(), name.trim(), duty.name(), from, to, celebrant(parish.getPublicId(), parish.getId(), name.trim(), duty), account);
        audit.record("CLERGY_ADDED", "CLERGY", id, parish.getPublicId(), name.trim() + " ; " + duty);
        return id;
    }

    @PreAuthorize("hasAuthority('liturgy:manage')")
    public UUID add(UUID parishId, MemberInput input) {
        return insert(parish(parishId, true), input.name(), input.duty(), input.startedOn(), input.endedOn(), input.userId());
    }

    @PreAuthorize("hasAuthority('liturgy:manage')")
    @CacheEvict(cacheNames = CacheConfig.AUTH_USER_DETAILS, allEntries = true)
    public void update(UUID parishId, UUID id, MemberInput input) {
        var parish = parish(parishId, true);
        long pid = parish.getId();
        var old = require(pid, id, input.version());
        checkDates(input.startedOn(), input.endedOn());
        checkOneCure(pid, id, input.duty(), input.startedOn(), input.endedOn());
        var account = checkedAccount(parish, id, input.userId());
        var participant = old.participantId() != null ? old.participantId() : celebrant(parishId, pid, input.name().trim(), input.duty());
        if (old.participantId() != null && !old.name().equals(input.name().trim())) {
            jdbc.update("UPDATE liturgy_participant SET name=?,version=version+1 WHERE public_id=? AND paroisse_id=?", input.name().trim(), participant, pid);
        }
        jdbc.update("UPDATE clergy_member SET name=?,duty=?,started_on=?,ended_on=?,participant_id=?,user_public_id=?,version=version+1 WHERE public_id=? AND paroisse_id=?",
                input.name().trim(), input.duty().name(), input.startedOn(), input.endedOn(), participant, account, id, pid);
        if (!Objects.equals(old.endedOn(), input.endedOn())) {
            if (input.endedOn() != null && participant != null) releaseAfter(pid, participant, input.endedOn());
            closeAccount(parish, account, input.endedOn());
        }
        audit.record("CLERGY_UPDATED", "CLERGY", id, parish.getPublicId(), "Fiche modifiée");
    }

    @PreAuthorize("hasAuthority('liturgy:manage')")
    @CacheEvict(cacheNames = CacheConfig.AUTH_USER_DETAILS, allEntries = true)
    public DepartureResult depart(UUID parishId, UUID id, DepartureInput input) {
        var parish = parish(parishId, true);
        long pid = parish.getId();
        var old = require(pid, id, input.version());
        checkDates(old.startedOn(), input.endedOn());
        jdbc.update("UPDATE clergy_member SET ended_on=?,version=version+1 WHERE public_id=? AND paroisse_id=?", input.endedOn(), id, pid);
        int masses = old.participantId() == null ? 0 : releaseAfter(pid, old.participantId(), input.endedOn());
        boolean closed = closeAccount(parish, old.userId(), input.endedOn());
        if (input.successorName() != null && !input.successorName().isBlank()) {
            insert(parish, input.successorName(), old.duty(), input.endedOn().plusDays(1), null, null);
        }
        audit.record("CLERGY_DEPARTURE", "CLERGY", id, parish.getPublicId(), "Dernier jour : " + input.endedOn());
        return new DepartureResult(masses, closed, !closed && old.userId() != null && accounts(parish).containsKey(old.userId()));
    }

    private int releaseAfter(long pid, UUID participant, LocalDate last) {
        return liturgy.release(pid, participant, last.plusDays(1).atStartOfDay(), last.plusYears(5).atStartOfDay());
    }

    /** Seul un responsable des comptes peut fixer le dernier jour d'accès. */
    private boolean closeAccount(Paroisse parish, UUID userId, LocalDate last) {
        if (userId == null || !access.hasPermission(Permission.USER_MANAGE)) return false;
        var user = accounts(parish).get(userId);
        if (user == null || Objects.equals(user.getStageFin(), last)) return user != null;
        user.setStageFin(last);
        if (last != null && last.isBefore(LocalDate.now(ZONE))) user.setTokenVersion(user.getTokenVersion() + 1);
        users.save(user);
        audit.record("USER_ACCESS_END_CHANGED", "USER", userId, parish.getPublicId(), last == null ? "Accès sans limite" : "Dernier jour d'accès : " + last);
        return true;
    }

    /** Pour une fiche ajoutée par erreur ; un départ se note, il ne s'efface pas. */
    @PreAuthorize("hasAuthority('liturgy:manage')")
    public void remove(UUID parishId, UUID id) {
        var parish = parish(parishId, true);
        if (jdbc.update("DELETE FROM clergy_member WHERE public_id=? AND paroisse_id=?", id, parish.getId()) != 1) throw new ResourceNotFoundException("Cette personne n’est plus dans la liste.");
        audit.record("CLERGY_REMOVED", "CLERGY", id, parish.getPublicId(), "Fiche retirée");
    }

    @PreAuthorize("hasAuthority('liturgy:manage')")
    public void visibility(UUID parishId, boolean visible) {
        var parish = parish(parishId, true);
        jdbc.update("UPDATE paroisse SET clergy_visible=? WHERE id=?", visible, parish.getId());
        audit.record("CLERGY_VISIBILITY", "CLERGY", parishId, parishId, visible ? "Visible par les fidèles" : "Masqué aux fidèles");
    }

    /** Noms et fonctions seulement, pour une paroisse ouverte aux fidèles qui a choisi de les montrer. */
    @Transactional(readOnly = true)
    @PlatformDatabaseScope
    public List<PublicMember> publicList(UUID parishId) {
        var today = LocalDate.now(ZONE);
        return jdbc.query("SELECT m.name,m.duty FROM clergy_member m JOIN paroisse p ON p.id=m.paroisse_id WHERE p.public_id=? AND p.liturgy_follow_up AND p.clergy_visible AND p.is_active AND NOT p.status_del AND NOT p.is_system AND p.statut_tenant='ACTIVE'"
                        + " AND (m.started_on IS NULL OR m.started_on<=?) AND (m.ended_on IS NULL OR m.ended_on>=?) ORDER BY m.started_on NULLS LAST,m.name LIMIT 50",
                (r, n) -> new PublicMember(r.getString(1), Duty.valueOf(r.getString(2))), parishId, today, today).stream()
                .sorted(Comparator.comparing(PublicMember::duty)).toList();
    }
}
