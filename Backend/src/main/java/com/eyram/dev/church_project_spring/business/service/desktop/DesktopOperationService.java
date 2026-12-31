package com.eyram.dev.church_project_spring.business.service.desktop;

import com.eyram.dev.church_project_spring.business.DTO.request.*;
import com.eyram.dev.church_project_spring.business.entities.Demande;
import com.eyram.dev.church_project_spring.business.enums.StatutValidationEnum;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import com.eyram.dev.church_project_spring.business.repositories.*;
import com.eyram.dev.church_project_spring.business.security.*;
import com.eyram.dev.church_project_spring.business.service.*;
import com.eyram.dev.church_project_spring.business.service.tenant.ParishStorageDirectory;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import tools.jackson.databind.*;
import jakarta.validation.*;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@Service
public class DesktopOperationService {
    public record Operation(@NotNull UUID operationId, @NotBlank String kind, @NotNull JsonNode payload, UUID recordedBy) {}
    public record Cash(@NotNull UUID demandePublicId, @NotNull @Positive Integer expectedMontant) {}
    public record Mutation(@NotNull UUID demandePublicId, @NotNull LocalDateTime expectedUpdatedAt, String intention, StatutValidationEnum statut) {}
    private final com.eyram.dev.church_project_spring.business.service.pastoral.PastoralService pastoral;
    private final com.eyram.dev.church_project_spring.business.service.collections.CollectionService collections;
    private final com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyService liturgy;
    private final EntityManager entities;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final Validator validator;
    private final DemandeService demandes;
    private final DetailsPaiementService paiements;
    private final ParoisseRepository parishes;
    private final DemandeRepository demandeRepository;
    private final TenantAccessService access;
    private final ParishStorageDirectory storage;
    private final com.eyram.dev.church_project_spring.business.service.caisse.AuteursGuichet authors;
    public DesktopOperationService(JdbcTemplate jdbc, ObjectMapper json, Validator validator,
            DemandeService demandes, DetailsPaiementService paiements, ParoisseRepository parishes,
            DemandeRepository demandeRepository, TenantAccessService access, EntityManager entities, ParishStorageDirectory storage,
            com.eyram.dev.church_project_spring.business.service.pastoral.PastoralService pastoral,
            com.eyram.dev.church_project_spring.business.service.collections.CollectionService collections,
            com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyService liturgy,
            com.eyram.dev.church_project_spring.business.service.caisse.AuteursGuichet authors) {
        this.authors=authors;
        this.pastoral=pastoral;this.collections=collections;this.liturgy=liturgy;
        this.jdbc=jdbc; this.json=json; this.validator=validator; this.demandes=demandes;
        this.paiements=paiements; this.parishes=parishes; this.demandeRepository=demandeRepository; this.access=access; this.entities=entities; this.storage=storage;
    }
    private <T> T validate(T value) {
        var errors=validator.validate(value);
        if (!errors.isEmpty()) throw new ConstraintViolationException(errors);
        return value;
    }
    private void permission(String required) {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities().stream().noneMatch(a -> required.equals(a.getAuthority())))
            throw new AccessDeniedException("Permission requise : " + required);
    }
    /** JDBC and JPA share the Spring transaction: claim, mutation and result commit atomically. */
    @Transactional(rollbackFor = Exception.class)
    public JsonNode execute(Operation input) throws Exception {
        validate(input);
        UUID owner=access.getCurrentUser().getPublicId();
        if(Set.of("PASTORAL","COLLECTION_DRAFT","LITURGY_ASSIGNMENTS").contains(input.kind()))return domain(input,owner);
        DemandeRequest request=null; Cash cash=null; Mutation mutation=null; Demande target=null; UUID parish;
        if ("CREATE_DEMANDE".equals(input.kind())) {
            permission("demand:edit");
            request=validate(json.treeToValue(input.payload(), DemandeRequest.class));
            if (request.userPublicId()!=null && !owner.equals(request.userPublicId()))
                throw new AccessDeniedException("Auteur différent du compte connecté");
            parish=request.paroissePublicId();
            access.checkParoisseAccess(parishes.findByPublicIdAndStatusDelFalse(parish)
                    .orElseThrow(() -> new IllegalArgumentException("Paroisse introuvable")));
        } else if (Set.of("CASH_PAYMENT","UPDATE_INTENTION","VALIDATE_DEMANDE","DELETE_DEMANDE").contains(input.kind())) {
            permission(switch(input.kind()) {case "CASH_PAYMENT" -> "payment:manage"; case "UPDATE_INTENTION" -> "demand:edit"; case "VALIDATE_DEMANDE" -> "demand:validate"; default -> "demand:delete";});
            UUID id;
            if("CASH_PAYMENT".equals(input.kind())) {cash=validate(json.treeToValue(input.payload(),Cash.class));id=cash.demandePublicId();}
            else {mutation=validate(json.treeToValue(input.payload(),Mutation.class));id=mutation.demandePublicId();
                if("UPDATE_INTENTION".equals(input.kind()))validate(new DemandeIntentionRequest(mutation.intention()));
                if("VALIDATE_DEMANDE".equals(input.kind()))validate(new DemandeValidationRequest(mutation.statut()));
            }
            target=demandeRepository.findByPublicIdWithAssociationsIncludingDeleted(id)
                    .orElseThrow(() -> new IllegalArgumentException("Demande introuvable"));
            access.checkParoisseAccess(target.getParoisse()); parish=target.getParoisse().getPublicId();
        } else throw new IllegalArgumentException("Opération desktop inconnue");
        storage.requireSharedStorage(parish);
        // Normalize object keys so equivalent JSON produces the same digest.
        Object normalized=json.convertValue(input.payload(), Object.class);
        String canonical=json.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValueAsString(normalized);
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        jdbc.update("INSERT INTO desktop_operation(owner_id,operation_id,kind,payload_hash,parish_id) VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING",
                owner,input.operationId(),input.kind(),hash,parish);
        var row=jdbc.queryForMap("SELECT kind,payload_hash,parish_id,response FROM desktop_operation WHERE parish_id=? AND operation_id=? FOR UPDATE",parish,input.operationId());
        if (!input.kind().equals(row.get("kind")) || !hash.equals(row.get("payload_hash")) || !parish.equals(row.get("parish_id")))
            throw new BusinessRuleException("Cet identifiant d'opération a déjà été utilisé pour un contenu différent");
        if (row.get("response")!=null) {
            JsonNode retained=json.readTree((String)row.get("response"));
            if(request!=null&&!retained.hasNonNull("localReference")){
                attachTrackingReference(input,owner,retained);
                jdbc.update("UPDATE desktop_operation SET response=? WHERE parish_id=? AND operation_id=?",json.writeValueAsString(retained),parish,input.operationId());
            }
            return retained;
        }
        Object result;
        if (request!=null) {
            var modes=jdbc.queryForList("SELECT mode FROM type_paiement WHERE public_id=? AND status_del=false",String.class,request.typePaiementPublicId());
            if(modes.size()!=1||!"ESPECES".equals(modes.get(0)))throw new BusinessRuleException("Sur le desktop, seul le paiement en espèces est disponible.");
            result=demandes.create(request,authors.transmis(input.recordedBy(),parishes.findByPublicIdAndStatusDelFalse(parish).orElseThrow()));
        }
        else {
            // Refresh after the row lock: another device may have changed it since authorization.
            jdbc.queryForList("SELECT id FROM demande WHERE public_id=? FOR UPDATE",target.getPublicId());
            entities.refresh(target);
            if(Boolean.TRUE.equals(target.getStatusDel()))throw new BusinessRuleException("Cette demande a été supprimée. Actualisez la liste.");
            UUID id=target.getPublicId();
            if(cash!=null) {
                if(target.getMontant().intValueExact()!=cash.expectedMontant())
                    throw new BusinessRuleException("Montant modifié : actualisez avant de confirmer l'encaissement");
                paiements.encaisserCaisse(id,authors.transmis(input.recordedBy(),target.getParoisse()));
            } else {
                if(!Objects.equals(target.getUpdatedAt(),mutation.expectedUpdatedAt()))
                    throw new BusinessRuleException("Cette demande a été modifiée sur le serveur. Actualisez et rapprochez les changements.");
                switch(input.kind()) {
                    case "UPDATE_INTENTION" -> demandes.updateIntention(id,new DemandeIntentionRequest(mutation.intention()));
                    case "VALIDATE_DEMANDE" -> demandes.updateValidation(id,new DemandeValidationRequest(mutation.statut()));
                    case "DELETE_DEMANDE" -> demandes.deleteByPublicId(id);
                    default -> throw new IllegalArgumentException("Opération inconnue");
                }
            }
            entities.flush(); entities.refresh(target);
            result=Boolean.TRUE.equals(target.getStatusDel())?Map.of("publicId",id,"deleted",true):demandes.getByPublicId(id);
        }
        JsonNode response=json.valueToTree(result);
        if(request!=null)attachTrackingReference(input,owner,response);
        jdbc.update("UPDATE desktop_operation SET response=? WHERE parish_id=? AND operation_id=?",json.writeValueAsString(response),parish,input.operationId());
        return response;
    }
    public record Domain(@NotNull UUID paroissePublicId,UUID entityId,@NotNull @PositiveOrZero Long version,@NotNull JsonNode values) {}
    private JsonNode domain(Operation input,UUID owner)throws Exception {
        String required=switch(input.kind()){case "PASTORAL"->"pastoral:manage";case "COLLECTION_DRAFT"->"collection:write";default->null;};
        // Équipes liturgiques : le droit exact dépend de la paroisse, LiturgyService le vérifie.
        if(required!=null)permission(required);else if(!access.hasPermission(Permission.LITURGY_MANAGE)&&!access.hasPermission(Permission.SCHEDULE_MANAGE))throw new AccessDeniedException("Votre rôle ne permet pas de modifier les équipes.");var d=validate(json.treeToValue(input.payload(),Domain.class));
        var p=parishes.findByPublicIdAndStatusDelFalse(d.paroissePublicId()).orElseThrow(()->new IllegalArgumentException("Paroisse introuvable"));
        access.checkParoisseAccess(p);storage.requireSharedStorage(d.paroissePublicId());
        String canonical=json.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValueAsString(json.convertValue(input.payload(),Object.class));
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        jdbc.update("INSERT INTO desktop_operation(owner_id,operation_id,kind,payload_hash,parish_id) VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING",owner,input.operationId(),input.kind(),hash,d.paroissePublicId());
        var receipt=jdbc.queryForMap("SELECT owner_id,kind,payload_hash,response FROM desktop_operation WHERE parish_id=? AND operation_id=? FOR UPDATE",d.paroissePublicId(),input.operationId());
        if(!owner.equals(receipt.get("owner_id"))||!input.kind().equals(receipt.get("kind"))||!hash.equals(receipt.get("payload_hash")))throw new BusinessRuleException("Cet identifiant d’opération a déjà été utilisé.");
        if(receipt.get("response")!=null)return json.readTree((String)receipt.get("response"));
        UUID id=d.entityId();long revision;
        if("PASTORAL".equals(input.kind())){
            var c=validate(json.treeToValue(d.values(),com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.Command.class));
            if(!input.operationId().equals(c.operationId())||!Objects.equals(id,c.entityId())||!d.version().equals(c.version()))throw new BusinessRuleException("Commande pastorale incohérente.");
            var saved=pastoral.command(d.paroissePublicId(),c);id=saved.id();revision=saved.version();
        }else if("COLLECTION_DRAFT".equals(input.kind())){
            var draft=validate(json.treeToValue(d.values(),com.eyram.dev.church_project_spring.business.service.collections.CollectionModels.Draft.class));
            if(!input.operationId().equals(draft.operationId())||!d.version().equals(draft.version()))throw new BusinessRuleException("Comptage incohérent.");
            if(id==null){if(d.version()!=0)throw new BusinessRuleException("Version initiale invalide.");id=collections.create(d.paroissePublicId(),draft);revision=0;}
            else{collections.update(d.paroissePublicId(),id,draft);revision=d.version()+1;}
        }else{
            if(id==null)throw new BusinessRuleException("Célébration requise.");
            var assignments=validate(json.treeToValue(d.values(),com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyModels.AssignmentsInput.class));
            if(!d.version().equals(assignments.version()))throw new BusinessRuleException("Version liturgique incohérente.");
            // Published plans must return to draft online before an offline edit is admitted.
            var states=jdbc.queryForList("SELECT status,source_state FROM liturgy_event WHERE public_id=? AND paroisse_id=?",id,p.getId());
            if(states.isEmpty()||!"DRAFT".equals(states.get(0).get("status"))||"REMOVED".equals(states.get(0).get("source_state")))throw new BusinessRuleException("Seule une équipe en brouillon sur un créneau actif peut être modifiée hors connexion.");
            liturgy.assign(d.paroissePublicId(),id,assignments);revision=d.version()+1;
        }
        var response=json.createObjectNode().put("publicId",id.toString()).put("paroissePublicId",d.paroissePublicId().toString()).put("version",revision);
        jdbc.update("UPDATE desktop_operation SET response=? WHERE parish_id=? AND operation_id=?",json.writeValueAsString(response),d.paroissePublicId(),input.operationId());return response;
    }
    private void attachTrackingReference(Operation input,UUID owner,JsonNode response){
            String reference="MSL-"+input.operationId().toString().toUpperCase(Locale.ROOT);UUID demandId=UUID.fromString(response.path("publicId").asString(""));
            int inserted=jdbc.update("INSERT INTO desktop_tracking_reference(reference,demande_public_id,owner_id,operation_id) VALUES (?,?,?,?) ON CONFLICT DO NOTHING",reference,demandId,owner,input.operationId());
            if(inserted==0&&!demandId.equals(jdbc.queryForObject("SELECT demande_public_id FROM desktop_tracking_reference WHERE reference=?",UUID.class,reference)))throw new BusinessRuleException("La référence locale est déjà utilisée par une autre demande");
            ((tools.jackson.databind.node.ObjectNode)response).put("localReference",reference);
    }

}
