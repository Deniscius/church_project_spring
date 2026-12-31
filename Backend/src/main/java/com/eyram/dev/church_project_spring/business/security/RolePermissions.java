package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.enums.UserRole;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Matrice RBAC centrale : un rôle applicatif regroupe des permissions métier.
 *
 * <p>Important : cette classe définit les capacités, pas le périmètre de données.
 * L'accès à une paroisse reste contrôlé séparément par {@link TenantAccessService}.</p>
 */
public final class RolePermissions {

    private static final Map<UserRole, Set<Permission>> ROLE_PERMISSIONS;

    static {
        EnumMap<UserRole, Set<Permission>> matrix = new EnumMap<>(UserRole.class);

        Set<Permission> parishRead = EnumSet.of(
                Permission.DASHBOARD_VIEW,
                Permission.DEMAND_READ,
                Permission.PAYMENT_READ,
                Permission.INVOICE_READ,
                Permission.SCHEDULE_READ,
                Permission.REQUEST_TYPE_READ,
                Permission.PRICING_READ,
                Permission.PARISH_READ,
                Permission.CHOIR_READ,
                Permission.PROFILE_READ
        );

        EnumSet<Permission> superAdmin = EnumSet.of(
                Permission.SYSTEM_ADMIN,
                Permission.ADMINISTRATIVE_AUDIT_READ,
                Permission.USER_MANAGE,
                Permission.PARISH_MANAGE,
                Permission.PARISH_SETTINGS_MANAGE,
                Permission.PARISH_ACCESS_MANAGE,
                Permission.PARISH_REGISTRATION_READ,
                Permission.PARISH_REGISTRATION_MANAGE,
                Permission.DEANERY_MANAGE,
                Permission.CHOIR_MANAGE,
                Permission.CHOIR_INVITE,
                Permission.PAYMENT_TYPE_MANAGE,
                Permission.FINANCE_READ,
                Permission.SAAS_PLAN_READ,
                Permission.SAAS_PLAN_MANAGE,
                Permission.SUBSCRIPTION_READ,
                Permission.SUBSCRIPTION_ACTIVATE,
                Permission.DEMAND_AUDIT,
                Permission.TREASURY_READ,
                Permission.RECEIPT_MANAGE,
                Permission.INVOICE_MANAGE,
                Permission.SCHEDULE_MANAGE,
                Permission.LITURGY_MANAGE,
                Permission.LITURGY_VALIDATE,
                Permission.CELEBRATION_MANAGE,
                Permission.CELEBRATION_SCHEDULE_MANAGE,
                Permission.REQUEST_TYPE_MANAGE,
                Permission.PRICING_MANAGE
        );
        superAdmin.add(Permission.COLLECTION_READ);
        superAdmin.add(Permission.PARISH_HISTORY_READ);
        superAdmin.addAll(parishRead);
        matrix.put(UserRole.SUPER_ADMIN, immutable(superAdmin));

        EnumSet<Permission> platformAccountant = EnumSet.of(
                Permission.FINANCE_READ,
                Permission.ADMINISTRATIVE_AUDIT_READ,
                Permission.PAYOUT_MANAGE,
                Permission.SUBSCRIPTION_READ,
                Permission.SUBSCRIPTION_CHECKOUT,
                Permission.SUBSCRIPTION_ACTIVATE,
                Permission.SUBSCRIPTION_MANAGE,
                Permission.PARISH_READ,
                Permission.PARISH_REGISTRATION_READ,
                Permission.PARISH_REGISTRATION_MANAGE,
                Permission.DASHBOARD_VIEW,
                Permission.DEMAND_READ,
                Permission.DEMAND_AUDIT,
                Permission.PAYMENT_READ,
                Permission.SCHEDULE_READ,
                Permission.SCHEDULE_MANAGE,
                Permission.REQUEST_TYPE_READ,
                Permission.REQUEST_TYPE_MANAGE,
                Permission.PRICING_READ,
                Permission.PRICING_MANAGE,
                Permission.PROFILE_READ
        );
        platformAccountant.add(Permission.COLLECTION_READ);
        matrix.put(UserRole.COMPTABLE, immutable(platformAccountant));

        // Traiter une demande et tenir la caisse reviennent au secrétariat ; accepter une messe spéciale, au curé.
        // L'administrateur garde les corrections : annuler un encaissement ou une demande non payée.
        EnumSet<Permission> admin = EnumSet.of(
                Permission.DEMAND_DELETE,
                Permission.DEMAND_AUDIT,
                Permission.PAYMENT_DELETE,
                Permission.TREASURY_READ,
                Permission.SUBSCRIPTION_CHECKOUT,
                Permission.RECEIPT_MANAGE,
                Permission.INVOICE_MANAGE,
                Permission.SCHEDULE_MANAGE,
                Permission.CELEBRATION_MANAGE,
                Permission.CELEBRATION_SCHEDULE_MANAGE,
                Permission.REQUEST_TYPE_MANAGE,
                Permission.PRICING_MANAGE,
                Permission.USER_MANAGE,
                Permission.PARISH_SETTINGS_MANAGE,
                Permission.CHOIR_MANAGE,
                Permission.CHOIR_INVITE
        );
        admin.addAll(EnumSet.of(Permission.COLLECTION_READ,Permission.COLLECTION_WRITE,Permission.COLLECTION_VALIDATE,Permission.COLLECTION_CLOSE));
        admin.add(Permission.PARISH_HISTORY_READ);
        admin.addAll(parishRead);
        matrix.put(UserRole.ADMIN, immutable(admin));

        // Le comptable demande les virements ; l'administrateur règle le compte bancaire.
        // Aucun des deux ne peut donc, seul, envoyer l'argent de la paroisse ailleurs.
        EnumSet<Permission> localAccountant = EnumSet.copyOf(parishRead);
        localAccountant.add(Permission.TREASURY_READ);
        localAccountant.add(Permission.TREASURY_MANAGE);
        localAccountant.add(Permission.DEMAND_AUDIT);
        localAccountant.add(Permission.PARISH_HISTORY_READ);
        localAccountant.addAll(EnumSet.of(Permission.COLLECTION_READ,Permission.COLLECTION_VALIDATE,Permission.COLLECTION_CLOSE));
        matrix.put(UserRole.COMPTABLE_LOCAL, immutable(localAccountant));

        EnumSet<Permission> secretary = EnumSet.copyOf(parishRead);
        secretary.add(Permission.DEMAND_EDIT);
        secretary.add(Permission.DEMAND_DATE_MANAGE);
        secretary.add(Permission.PAYMENT_MANAGE);
        secretary.add(Permission.TREASURY_READ);
        secretary.add(Permission.CELEBRATION_MANAGE);
        secretary.add(Permission.CELEBRATION_SCHEDULE_MANAGE);
        secretary.addAll(EnumSet.of(Permission.COLLECTION_READ,Permission.COLLECTION_WRITE));
        matrix.put(UserRole.SECRETAIRE, immutable(secretary));

        EnumSet<Permission> priest = EnumSet.copyOf(parishRead);
        priest.add(Permission.DEMAND_VALIDATE);
        priest.add(Permission.PARISH_HISTORY_READ);
        priest.add(Permission.CELEBRATION_MANAGE);
        priest.addAll(EnumSet.of(Permission.COLLECTION_READ,Permission.COLLECTION_VALIDATE,Permission.COLLECTION_CLOSE));
        matrix.put(UserRole.CURE, immutable(priest));
        // Le vicaire remplace le curé au quotidien : mêmes droits, tracés à son propre nom,
        // sauf l'admission aux sacrements (plus bas).
        matrix.put(UserRole.VICAIRE, immutable(priest));

        // Pastoral responsibilities never alter this explicit application permission matrix.
        for(var role : new UserRole[]{UserRole.ADMIN,UserRole.SECRETAIRE,UserRole.CURE,UserRole.VICAIRE,UserRole.COMPTABLE_LOCAL}) {
            var permissions=EnumSet.copyOf(matrix.get(role));permissions.add(Permission.PASTORAL_READ);
            if(role!=UserRole.COMPTABLE_LOCAL)permissions.addAll(EnumSet.of(Permission.PASTORAL_MANAGE,Permission.PASTORAL_CONTACTS));
            // Le secrétariat prépare les équipes et note les réponses ; le clergé et l'administrateur les valident.
            if(role!=UserRole.COMPTABLE_LOCAL)permissions.add(Permission.LITURGY_MANAGE);
            if(role==UserRole.ADMIN||role==UserRole.CURE||role==UserRole.VICAIRE)permissions.add(Permission.PASTORAL_PUBLISH);
            // L'équipe d'une messe est validée par le curé ou un vicaire, jamais par l'administration.
            if(role==UserRole.CURE||role==UserRole.VICAIRE)permissions.add(Permission.LITURGY_VALIDATE);
            permissions.add(Permission.AGENDA_READ);
            if(role==UserRole.CURE||role==UserRole.VICAIRE)permissions.add(Permission.PROGRAM_VALIDATE);
            // Admettre à un sacrement reste la décision du curé.
            if(role==UserRole.CURE)permissions.add(Permission.CATECHISM_ADMIT);
            // Les fiches des catéchisés sont celles d'enfants : ni la caisse ni la plateforme n'y ont accès.
            if(role!=UserRole.COMPTABLE_LOCAL)permissions.addAll(EnumSet.of(Permission.CATECHISM_MANAGE,Permission.CATECHISM_TEACH));
            matrix.put(role,immutable(permissions));
        }
        // Le catéchiste fait l'appel de ses groupes ; le service vérifie qu'ils sont bien les siens.
        matrix.put(UserRole.CATECHISTE,immutable(EnumSet.of(Permission.PROFILE_READ,Permission.AGENDA_READ,Permission.CATECHISM_TEACH)));
        ROLE_PERMISSIONS = Collections.unmodifiableMap(matrix);
    }

    private RolePermissions() {
    }

    public static Set<Permission> permissionsFor(UserRole role) {
        if (role == null) {
            return Set.of();
        }
        return ROLE_PERMISSIONS.getOrDefault(role, Set.of());
    }

    public static Set<String> authoritiesFor(UserRole role) {
        return permissionsFor(role).stream()
                .map(Permission::authority)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public static boolean hasPermission(UserRole role, Permission permission) {
        return permission != null && permissionsFor(role).contains(permission);
    }

    public static boolean hasAuthority(UserRole role, String authority) {
        return authority != null && authoritiesFor(role).contains(authority);
    }

    public static boolean canRead(UserRole role) {
        return hasPermission(role, Permission.DEMAND_READ);
    }

    public static boolean canCreate(UserRole role) {
        return hasPermission(role, Permission.DEMAND_EDIT);
    }

    public static boolean canEdit(UserRole role) {
        return hasPermission(role, Permission.DEMAND_EDIT);
    }

    public static boolean canDelete(UserRole role) {
        return hasPermission(role, Permission.DEMAND_DELETE);
    }

    public static boolean canValidate(UserRole role) {
        return hasPermission(role, Permission.DEMAND_VALIDATE);
    }

    public static boolean isAdmin(UserRole role) {
        return role == UserRole.ADMIN || role == UserRole.SUPER_ADMIN;
    }

    public static boolean isSuperAdmin(UserRole role) {
        return role == UserRole.SUPER_ADMIN;
    }

    public static boolean isAdminOrSuperAdmin(UserRole role) {
        return isAdmin(role);
    }

    /** Ordre d'affichage uniquement ; ne doit pas servir à autoriser une action. */
    public static UserRole[] getHierarchy() {
        return new UserRole[]{
                UserRole.SUPER_ADMIN,
                UserRole.COMPTABLE,
                UserRole.ADMIN,
                UserRole.COMPTABLE_LOCAL,
                UserRole.SECRETAIRE,
                UserRole.CURE,
                UserRole.VICAIRE,
                UserRole.CATECHISTE
        };
    }

    private static Set<Permission> immutable(Set<Permission> permissions) {
        return Collections.unmodifiableSet(EnumSet.copyOf(permissions));
    }
}
