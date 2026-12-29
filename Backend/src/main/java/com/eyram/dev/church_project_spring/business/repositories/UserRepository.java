package com.eyram.dev.church_project_spring.business.repositories;

import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.enums.UserRole;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByPublicIdAndStatusDelFalse(UUID publicId);

    /** Compte supprimé compris : son nom reste lisible dans l'historique. */
    Optional<User> findByPublicId(UUID publicId);

    @EntityGraph(attributePaths = {
            "paroisseAccesses",
            "paroisseAccesses.paroisse"
    })
    Optional<User> findByUsernameIgnoreCaseAndStatusDelFalse(String username);

    Optional<User> findByEmailIgnoreCaseAndStatusDelFalse(String email);

    boolean existsByUsernameIgnoreCaseAndStatusDelFalse(String username);

    boolean existsByEmailIgnoreCaseAndStatusDelFalse(String email);

    boolean existsByEmailIgnoreCaseAndStatusDelFalseAndPublicIdNot(String email, UUID publicId);

    List<User> findByStatusDelFalseOrderByNomAscPrenomAsc();

    long countByStatusDelFalse();

    long countByStatusDelFalseAndIsActiveTrueAndIsGlobalTrueAndRole(UserRole role);

    List<User> findByStatusDelFalseAndIsActiveTrueAndIsGlobalTrueAndRole(UserRole role);
}
