package com.eyram.dev.church_project_spring.business.service.caisse;

import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseAccessRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.business.security.Permission;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Dit qui a enregistré une demande ou reçu des espèces. */
@Component
@RequiredArgsConstructor
public class AuteursGuichet {
    private final TenantAccessService access;
    private final UserRepository users;
    private final ParoisseAccessRepository accesses;

    /** Vide quand le fidèle fait lui-même sa demande en ligne. */
    public Optional<AuteurGuichet> auGuichet(Paroisse paroisse) {
        if (!access.isAuthenticated() || !access.hasPermission(Permission.DEMAND_EDIT)
                || !access.canAccessParoisse(paroisse)) {
            return Optional.empty();
        }
        return Optional.of(courant());
    }

    public AuteurGuichet courant() {
        return AuteurGuichet.de(access.getCurrentUser());
    }

    /**
     * Sur un poste partagé, une collègue peut transmettre ce qu'une autre a enregistré sans connexion.
     * L'opération reste au nom de celle qui l'a faite, si elle travaille ou a travaillé dans la paroisse.
     */
    public AuteurGuichet transmis(UUID publicId, Paroisse paroisse) {
        AuteurGuichet courant = courant();
        if (publicId == null || publicId.equals(courant.publicId())) {
            return courant;
        }
        return users.findByPublicId(publicId)
                .filter(user -> accesses.existsByUserAndParoisse(user, paroisse))
                .map(AuteurGuichet::de)
                .orElse(courant);
    }
}
