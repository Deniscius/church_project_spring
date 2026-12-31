package com.eyram.dev.church_project_spring.business.security;

/**
 * Permissions métier canoniques utilisées comme authorities Spring Security.
 *
 * <p>Le backend reste la source de vérité : le frontend peut masquer/afficher
 * des actions à partir de ces authorities, mais la décision de sécurité finale
 * est toujours prise côté serveur.</p>
 */
public enum Permission {
    DASHBOARD_VIEW("dashboard:view"),

    DEMAND_READ("demand:read"),
    DEMAND_EDIT("demand:edit"),
    DEMAND_DELETE("demand:delete"),
    DEMAND_VALIDATE("demand:validate"),
    DEMAND_AUDIT("demand:audit"),
    DEMAND_DATE_MANAGE("demand-date:manage"),

    PAYMENT_READ("payment:read"),
    PAYMENT_MANAGE("payment:manage"),
    PAYMENT_DELETE("payment:delete"),

    PASTORAL_READ("pastoral:read"),
    PASTORAL_MANAGE("pastoral:manage"),
    PASTORAL_CONTACTS("pastoral:contacts"),
    PASTORAL_PUBLISH("pastoral:publish"),

    COLLECTION_READ("collection:read"),
    COLLECTION_WRITE("collection:write"),
    COLLECTION_VALIDATE("collection:validate"),
    COLLECTION_CLOSE("collection:close"),
    TREASURY_READ("treasury:read"),
    TREASURY_MANAGE("treasury:manage"),
    PAYOUT_MANAGE("payout:manage"),

    SUBSCRIPTION_READ("subscription:read"),
    SUBSCRIPTION_CHECKOUT("subscription:checkout"),
    SUBSCRIPTION_ACTIVATE("subscription:activate"),
    SUBSCRIPTION_MANAGE("subscription:manage"),

    RECEIPT_MANAGE("receipt:manage"),

    INVOICE_READ("invoice:read"),
    INVOICE_MANAGE("invoice:manage"),

    SCHEDULE_READ("schedule:read"),
    SCHEDULE_MANAGE("schedule:manage"),
    LITURGY_MANAGE("liturgy:manage"),
    LITURGY_VALIDATE("liturgy:validate"),
    CELEBRATION_MANAGE("celebration:manage"),
    CELEBRATION_SCHEDULE_MANAGE("celebration-schedule:manage"),

    REQUEST_TYPE_READ("request-type:read"),
    REQUEST_TYPE_MANAGE("request-type:manage"),

    PRICING_READ("pricing:read"),
    PRICING_MANAGE("pricing:manage"),

    USER_MANAGE("user:manage"),
    PARISH_READ("parish:read"),
    PARISH_MANAGE("parish:manage"),
    PARISH_SETTINGS_MANAGE("parish-settings:manage"),
    PARISH_ACCESS_MANAGE("parish-access:manage"),
    PARISH_REGISTRATION_READ("parish-registration:read"),
    PARISH_REGISTRATION_MANAGE("parish-registration:manage"),
    DEANERY_MANAGE("deanery:manage"),
    CHOIR_READ("choir:read"),
    CHOIR_MANAGE("choir:manage"),
    CHOIR_INVITE("choir:invite"),
    PAYMENT_TYPE_MANAGE("payment-type:manage"),

    FINANCE_READ("finance:read"),

    SAAS_PLAN_READ("saas-plan:read"),
    SAAS_PLAN_MANAGE("saas-plan:manage"),

    /** Agenda commun de la paroisse : ni nom d'enfant, ni coordonnées. */
    AGENDA_READ("agenda:read"),
    /** Dernier mot sur les programmes des groupes : le curé ou un vicaire. */
    PROGRAM_VALIDATE("program:validate"),
    CATECHISM_TEACH("catechism:teach"),
    CATECHISM_MANAGE("catechism:manage"),
    CATECHISM_ADMIT("catechism:admit"),

    PROFILE_READ("profile:read"),
    ADMINISTRATIVE_AUDIT_READ("administrative-audit:read"),
    PARISH_HISTORY_READ("parish-history:read"),
    SYSTEM_ADMIN("system:admin");

    private final String authority;

    Permission(String authority) {
        this.authority = authority;
    }

    public String authority() {
        return authority;
    }
}
