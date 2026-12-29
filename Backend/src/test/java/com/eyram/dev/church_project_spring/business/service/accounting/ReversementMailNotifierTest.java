package com.eyram.dev.church_project_spring.business.service.accounting;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eyram.dev.church_project_spring.business.entities.DemandeReversement;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.entities.ParoisseAccess;
import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.enums.StatutReversement;
import com.eyram.dev.church_project_spring.business.enums.UserRole;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseAccessRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.business.service.email.EmailAddressService;
import com.eyram.dev.church_project_spring.notifications.AppMailService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReversementMailNotifierTest {

    private static final String RIB = "TG0055123456";

    private final AppMailService mail = mock(AppMailService.class);
    private final UserRepository users = mock(UserRepository.class);
    private final EmailAddressService addresses = mock(EmailAddressService.class);
    private final ParoisseAccessRepository accesses = mock(ParoisseAccessRepository.class);
    private final ReversementMailNotifier notifier = new ReversementMailNotifier(mail, users, addresses, accesses);
    private final Paroisse parish = new Paroisse();

    @BeforeEach
    void setUp() {
        parish.setNom("Saint-Pierre");
        parish.setNomBanque("Ecobank Togo");
        parish.setIbanOrRib(RIB);
        when(addresses.contactOf(parish)).thenReturn("paroisse@example.test");
        var team = List.of(
                access("admin@example.test", UserRole.ADMIN, true),
                access("PAROISSE@example.test", UserRole.CURE, true),
                access("cure@example.test", UserRole.CURE, true),
                access("ancien@example.test", UserRole.CURE, false),
                access("comptable@example.test", UserRole.COMPTABLE_LOCAL, true),
                access("secretaire@example.test", UserRole.SECRETAIRE, true));
        when(accesses.findByParoisseAndStatusDelFalse(parish)).thenReturn(team);
    }

    @Test
    void aRequestIsAnnouncedOnceToTheParishAndItsLeadersWithTheRequesterAndAHiddenAccountNumber() {
        notifier.notifyParoisseNouvelleDemande(request());

        for (String to : List.of("paroisse@example.test", "admin@example.test", "cure@example.test")) {
            verify(mail).sendTextAsync(eq(to), anyString(),
                    argThat(body -> body.contains("Ama Koffi") && body.contains("3456") && !body.contains(RIB)));
        }
        verifyNoMoreInteractions(mail);
    }

    @Test
    void aBankAccountChangeIsAnnouncedToThoseWhoDidNotMakeIt() {
        notifier.notifyCompteBancaireModifie(parish);

        for (String to : List.of("paroisse@example.test", "cure@example.test", "comptable@example.test")) {
            verify(mail).sendTextAsync(eq(to), anyString(), argThat(body -> !body.contains(RIB)));
        }
        verifyNoMoreInteractions(mail);
    }

    @Test
    void theDecisionAlsoReachesTheRequester() {
        var request = request();
        request.setStatut(StatutReversement.PAYE);
        request.setReferenceVirement("VIR-1");
        request.setTraitePar(UUID.randomUUID().toString());
        var requester = user("comptable@example.test", UserRole.COMPTABLE_LOCAL, true);
        when(users.findByPublicIdAndStatusDelFalse(request.getDemandeParPublicId())).thenReturn(Optional.of(requester));

        notifier.notifyParoisseDecision(request);

        for (String to : List.of("paroisse@example.test", "comptable@example.test")) {
            verify(mail).sendTextAsync(eq(to), anyString(),
                    argThat(body -> body.contains("VIR-1") && !body.contains(request.getTraitePar())));
        }
        verifyNoMoreInteractions(mail);
    }

    private DemandeReversement request() {
        var request = new DemandeReversement();
        request.setPublicId(UUID.randomUUID());
        request.setParoisse(parish);
        request.setMontant(4000);
        request.setNomBanque("Ecobank Togo");
        request.setIbanOrRib(RIB);
        request.setDemandeParPublicId(UUID.randomUUID());
        request.setDemandeParNom("Ama Koffi");
        return request;
    }

    private static ParoisseAccess access(String email, UserRole role, boolean active) {
        var access = new ParoisseAccess();
        access.setUser(user(email, role, active));
        access.setActive(active);
        return access;
    }

    private static User user(String email, UserRole role, boolean active) {
        var user = new User();
        user.setEmail(email);
        user.setRole(role);
        user.setIsActive(active);
        return user;
    }
}
