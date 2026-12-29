package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.config.RateLimitProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class PublicRateLimitFilterTest {

    @Test
    void refusedRequestKeepsItsAccents() throws Exception {
        PublicRateLimitFilter filter = new PublicRateLimitFilter(new RateLimitProperties(true, 1, 1, 1, 1, 1), new ClientAddress(""));
        MockHttpServletResponse response = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            response = new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("GET", "/paroisses/public"), response, new MockFilterChain());
        }

        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(new String(response.getContentAsByteArray(), StandardCharsets.UTF_8))
                .contains("Trop de requêtes. Réessayez dans une minute.");
    }

    @Test
    void neitherAnEncodedPathNorAForgedAddressEscapesTheLimit() throws Exception {
        PublicRateLimitFilter filter = new PublicRateLimitFilter(
                new RateLimitProperties(true, 9, 9, 1, 9, 9), new ClientAddress("CF-Connecting-IP"));
        assertThat(login(filter, "/auth/login", "10.0.0.1")).isEqualTo(200);
        assertThat(login(filter, "/auth/l%6fgin", "10.0.0.2")).isEqualTo(429);
        assertThat(login(filter, "/auth//login;a=1", "10.0.0.3")).isEqualTo(429);
    }

    /** L'adresse vue par le serveur change à chaque essai, celle donnée par le proxy reste la même. */
    private static int login(PublicRateLimitFilter filter, String path, String forged) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr(forged);
        request.addHeader("CF-Connecting-IP", "41.207.1.2");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }

    @Test
    void anInvalidProxyHeaderIsIgnored() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("41.207.1.2");
        for (String value : new String[] {"example.com", "1.2.3", "dead", "1.2.3.4, 5.6.7.8"}) {
            request.removeHeader("X-Ip");
            request.addHeader("X-Ip", value);
            assertThat(new ClientAddress("X-Ip").of(request)).as(value).isEqualTo("41.207.1.2");
        }
    }
}
