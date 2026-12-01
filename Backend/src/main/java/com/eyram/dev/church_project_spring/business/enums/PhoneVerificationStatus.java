package com.eyram.dev.church_project_spring.business.enums;

/**
 * Cycle de vie d'un challenge de vérification téléphonique.
 */
public enum PhoneVerificationStatus {
    PENDING,
    VERIFIED,
    CONSUMED,
    EXPIRED,
    BLOCKED
}
