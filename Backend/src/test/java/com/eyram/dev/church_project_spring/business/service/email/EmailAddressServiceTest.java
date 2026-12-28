package com.eyram.dev.church_project_spring.business.service.email;

import com.eyram.dev.church_project_spring.business.repositories.ParoisseAccessRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EmailAddressServiceTest {

    private final MailDomainLookup lookup = mock(MailDomainLookup.class);
    private final EmailAddressService service = new EmailAddressService(
            mock(UserRepository.class), mock(ParoisseAccessRepository.class), lookup, true);

    @ParameterizedTest
    @ValueSource(strings = {"afi", "afi@", "@gmail.com", "afi@gmail", "afi mensah@gmail.com", "afi@gmail..com", "afi@.com", "a@b@gmail.com"})
    void aBadlyWrittenAddressIsRefusedWithoutAskingTheNetwork(String address) {
        assertThatThrownBy(() -> service.requireReachable(address)).hasMessageContaining("mal écrite");
        verifyNoInteractions(lookup);
    }

    @Test
    void nothingWrittenIsNotAnError() {
        assertThat(service.requireReachable("  ")).isNull();
        assertThat(service.requireReachable(null)).isNull();
    }

    @Test
    void aDomainWithoutMailIsRefusedAndRemembered() {
        when(lookup.ask("gmial.zz")).thenReturn(MailDomainLookup.Answer.NO_MAIL);
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> service.requireReachable("afi@gmial.zz"))
                    .isInstanceOf(BusinessRuleException.class).hasMessageContaining("gmial.zz");
        }
        verify(lookup, times(1)).ask("gmial.zz");
    }

    @Test
    void aNetworkFailureNeverBlocksAndIsAskedAgain() {
        when(lookup.ask("paroisse.tg")).thenReturn(MailDomainLookup.Answer.UNKNOWN);
        assertThat(service.requireReachable("Secretariat@Paroisse.tg")).isEqualTo("secretariat@paroisse.tg");
        service.requireReachable("secretariat@paroisse.tg");
        verify(lookup, times(2)).ask("paroisse.tg");
    }

    @Test
    void anAccentedDomainIsAskedInItsNetworkForm() {
        when(lookup.ask("xn--glise-9ra.tg")).thenReturn(MailDomainLookup.Answer.MAIL);
        assertThat(service.requireReachable("cure@église.tg")).isEqualTo("cure@église.tg");
    }
}
