package com.eyram.dev.church_project_spring.business.security;

import static org.assertj.core.api.Assertions.*;

import com.eyram.dev.church_project_spring.business.utils.exception.TooManyAttemptsException;
import org.junit.jupiter.api.Test;

class LoginAttemptsTest {
    private final LoginAttempts attempts = new LoginAttempts();

    @Test
    void anAccountIsProtectedHoweverItsNameIsTyped() {
        for (int n = 0; n < LoginAttempts.MAX; n++) attempts.begin(n % 2 == 0 ? "Afi.Mensah" : " afi.mensah ");
        assertThatThrownBy(() -> attempts.begin("afi.mensah")).isInstanceOf(TooManyAttemptsException.class);
        assertThatCode(() -> attempts.begin("kossi")).doesNotThrowAnyException();
    }

    @Test
    void aSuccessfulLoginStartsAgainFromZero() {
        for (int n = 0; n < LoginAttempts.MAX; n++) attempts.begin("afi");
        attempts.clear("AFI");
        assertThatCode(() -> attempts.begin("afi")).doesNotThrowAnyException();
    }
}
