package com.eyram.dev.church_project_spring.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.eyram.dev.church_project_spring.notifications.internal.SmsOutbox;
import org.junit.jupiter.api.Test;

class SmsServiceTest {
    private final SmsOutbox outbox = mock(SmsOutbox.class);
    private final SmsProperties properties = new SmsProperties();
    private final SmsService service = new SmsService(outbox, properties);

    @Test
    void nothingLeavesUntilTheServiceIsSwitchedOnWithItsKey() {
        service.send("a", "90123456", "Bonjour");
        properties.setEnabled(true);
        service.send("a", "90123456", "Bonjour");
        verifyNoInteractions(outbox);
        properties.setApiToken("cle");
        service.send("a", "90 12 34 56", "Bonjour");
        verify(outbox).enqueue("a", "+22890123456", "Bonjour");
    }

    @Test
    void onlyTogoleseMobileNumbersAreAccepted() {
        assertThat(SmsService.togolese("+228 90 12 34 56")).isEqualTo("+22890123456");
        assertThat(SmsService.togolese("0022870123456")).isEqualTo("+22870123456");
        assertThat(SmsService.togolese("+33612345678")).isNull();
        assertThat(SmsService.togolese("22212345")).isNull();
        assertThat(SmsService.togolese(null)).isNull();
    }

    @Test
    void lettersOutsideTheSmsAlphabetLoseTheirAccentOnly() {
        assertThat(SmsService.plain("Reçu  à l’église du Sacré-Cœur, août")).isEqualTo("Recu à l'église du Sacré-Coeur, aout");
    }
}
