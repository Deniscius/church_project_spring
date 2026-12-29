package com.eyram.dev.church_project_spring.business.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eyram.dev.church_project_spring.business.config.DemandePaymentProperties;
import com.eyram.dev.church_project_spring.business.entities.*;
import com.eyram.dev.church_project_spring.business.repositories.DemandeRepository;
import com.eyram.dev.church_project_spring.notifications.AppMailService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class TrackingCodeRecoveryTest {
    private final DemandeRepository demandes = mock(DemandeRepository.class);
    private final AppMailService mail = mock(AppMailService.class);
    private final TrackingCodeRecovery recovery =
            new TrackingCodeRecovery(demandes, mail, new DemandePaymentProperties());

    private static Demande demande(String code, String email) {
        Paroisse paroisse = new Paroisse();
        paroisse.setNom("Saint-Pierre");
        Demande demande = new Demande();
        demande.setCodeSuivie(code);
        demande.setEmailFidele(email);
        demande.setIntention("Repos de l'âme de Kossi");
        demande.setParoisse(paroisse);
        return demande;
    }

    @Test
    void eachAddressReceivesOnlyItsOwnCodesAndNeverTheIntention() {
        when(demandes.findRecentWithEmailByTelFideleIn(anyCollection(), any())).thenReturn(List.of(
                demande("MS-SP-1", "afi@example.test"), demande("MS-SP-2", "yao@example.test"),
                demande("MS-SP-3", " Afi@example.test ")));
        recovery.sendByPhone("+228 90 11 22 33");

        ArgumentCaptor<String> afi = ArgumentCaptor.forClass(String.class);
        verify(mail).sendTextAsync(eq("afi@example.test"), eq("Vos codes de suivi"), afi.capture());
        assertThat(afi.getValue()).contains("MS-SP-1", "MS-SP-3", "Saint-Pierre", "/suivi")
                .doesNotContain("MS-SP-2", "Kossi", "yao");
        verify(mail).sendTextAsync(eq("yao@example.test"), eq("Votre code de suivi"), contains("MS-SP-2"));
        verifyNoMoreInteractions(mail);
    }

    @Test
    void repeatedClicksSendOneMessageHoweverTheNumberIsTyped() {
        when(demandes.findRecentWithEmailByTelFideleIn(anyCollection(), any()))
                .thenReturn(List.of(demande("MS-SP-1", "afi@example.test")));
        for (String phone : List.of("+22890112233", "0022890112233", "228 90-11-22-33")) recovery.sendByPhone(phone);
        verify(mail, times(1)).sendTextAsync(any(), any(), any());
    }
}
