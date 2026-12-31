package com.eyram.dev.church_project_spring.business.entities;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import lombok.NoArgsConstructor;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.UuidGenerator;

import com.eyram.dev.church_project_spring.business.enums.UserRole;
import com.eyram.dev.church_project_spring.business.utils.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @UuidGenerator
    @Column(name = "public_id", nullable = false, unique = true, updatable = false)
    private UUID publicId;

    @Column(name = "nom", length = 100, nullable = false)
    private String nom;

    @Column(name = "prenom", length = 150, nullable = false)
    private String prenom;

    @Column(name = "username", length = 100, nullable = false)
    private String username;

    @Column(name = "email", length = 150)
    private String email;

    /** Moment où le titulaire a prouvé qu'il reçoit ses messages à cette adresse. */
    @Column(name = "email_verified_at")
    private java.time.LocalDateTime emailVerifiedAt;

    /** Dernier jour d'accès d'un stagiaire, ou d'un prêtre nommé ailleurs ; vide pour un compte sans limite. */
    @Column(name = "stage_fin")
    private java.time.LocalDate stageFin;

    @Column(name = "telephone", length = 50)
    private String telephone;

    @JsonIgnore
    @Column(name = "password", nullable = false)
    private String password;

    @Transient
    @JsonIgnore
    public boolean isStageTermine() {
        return stageFin != null && stageFin.isBefore(java.time.LocalDate.now(java.time.ZoneId.of("Africa/Lome")));
    }

    @Column(name = "is_global", nullable = false)
    private Boolean isGlobal = false;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    /** Incrémentée après toute modification sensible afin de révoquer les JWT antérieurs. */
    @Column(name = "token_version", nullable = false)
    private Long tokenVersion = 0L;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 32)
    @Check(constraints = "(role IN ('SECRETAIRE', 'CURE', 'VICAIRE', 'CATECHISTE', 'ADMIN', 'COMPTABLE_LOCAL', 'COMPTABLE', 'SUPER_ADMIN'))")
    private UserRole role;

    @JsonIgnore
    @OneToMany(mappedBy = "user")
    private List<ParoisseAccess> paroisseAccesses = new ArrayList<>();

    @Transient
    public String getFullName() {
        return ((nom != null ? nom : "") + " " + (prenom != null ? prenom : "")).trim();
    }
}
