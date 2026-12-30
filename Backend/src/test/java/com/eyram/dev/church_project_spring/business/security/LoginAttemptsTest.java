package com.eyram.dev.church_project_spring.business.security;

import static org.assertj.core.api.Assertions.*;

import com.eyram.dev.church_project_spring.business.config.JwtProperties;
import com.eyram.dev.church_project_spring.business.security.jwt.AuthCookieService;
import com.eyram.dev.church_project_spring.business.utils.exception.TooManyAttemptsException;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class LoginAttemptsTest {
    private final JwtProperties properties = new JwtProperties("cle-de-test", "i", "a", 1000, "MS_AT", true, "None", "/", true);
    private final LoginAttempts attempts = new LoginAttempts(
            new LoginOrigin(new ClientAddress("X-Ip"), new AuthCookieService(properties), properties));

    @AfterEach
    void leave() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void anAccountIsProtectedHoweverItsNameIsTyped() {
        from("41.0.0.1");
        for (int n = 0; n < LoginAttempts.MAX; n++) attempts.begin(n % 2 == 0 ? "Afi.Mensah" : " afi.mensah ");
        assertThatThrownBy(() -> attempts.begin("afi.mensah")).isInstanceOf(TooManyAttemptsException.class);
        assertThatCode(() -> attempts.begin("kossi")).doesNotThrowAnyException();
    }

    @Test
    void aSuccessfulLoginOrANewPasswordStartsAgainFromZero() {
        from("41.0.0.1");
        for (int n = 0; n < LoginAttempts.MAX; n++) attempts.begin("afi");
        attempts.succeeded("AFI");
        for (int n = 0; n < LoginAttempts.MAX; n++) attempts.begin("afi");
        attempts.clear("AFI");
        assertThatCode(() -> attempts.begin("afi")).doesNotThrowAnyException();
    }

    @Test
    void aStrangerCannotGuessWithoutEndNorLockTheKnownDevice() {
        MockHttpServletResponse login = from("41.0.0.1");
        attempts.succeeded("afi");
        String[] device = login.getHeader("Set-Cookie").split(";")[0].split("=", 2);

        int tried = 0;
        for (int n = 0; n < 100; n++) {
            from("10.0.0." + n);
            try {
                attempts.begin("afi");
                tried++;
            } catch (TooManyAttemptsException blocked) {
                // attendu au-delà du total commun
            }
        }
        assertThat(tried).isEqualTo(LoginAttempts.MAX_STRANGERS);

        from("41.0.0.1", new Cookie(device[0], device[1]));
        for (int n = 0; n < LoginAttempts.MAX; n++) attempts.begin("afi");
        assertThatThrownBy(() -> attempts.begin("afi")).isInstanceOf(TooManyAttemptsException.class);

        // Un cookie retouché, ou celui d'un autre compte, ne vaut rien.
        from("10.0.1.1", new Cookie(device[0], device[1].replace('.', 'x')));
        assertThatThrownBy(() -> attempts.begin("afi")).isInstanceOf(TooManyAttemptsException.class);
    }

    private static MockHttpServletResponse from(String address, Cookie... cookies) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/login");
        request.addHeader("X-Ip", address);
        if (cookies.length > 0) request.setCookies(cookies);
        MockHttpServletResponse response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
        return response;
    }
}
