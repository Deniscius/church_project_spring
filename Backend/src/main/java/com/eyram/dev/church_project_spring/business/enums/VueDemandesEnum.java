package com.eyram.dev.church_project_spring.business.enums;

/** Listes de travail du secrétariat. */
public enum VueDemandesEnum {
    /** Réponse attendue, ou messe proche encore impayée. */
    A_TRAITER,
    /** Au moins une messe reste à célébrer. */
    A_VENIR,
    TOUTES,
    ARCHIVEES
}
