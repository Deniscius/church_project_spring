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
        PublicRateLimitFilter filter = new PublicRateLimitFilter(new RateLimitProperties(true, 1, 1, 1, 1, 1, 1, 1), new ClientAddress(""));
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
                new RateLimitProperties(true, 9, 9, 1, 9, 9, 9, 9), new ClientAddress("CF-Connecting-IP"));
        assertThat(login(filter, "/auth/login", "10.0.0.1")).isEqualTo(200);
        assertThat(login(filter, "/auth/l%6fgin", "10.0.0.2")).isEqualTo(429);
        assertThat(login(filter, "/auth//login;a=1", "10.0.0.3")).isEqualTo(429);
    }

    @Test
    void oneIpv6SubscriberCannotEscapeByChangingAddress() throws Exception {
        PublicRateLimitFilter filter = new PublicRateLimitFilter(
                new RateLimitProperties(true, 9, 9, 1, 9, 9, 9, 9), new ClientAddress("X-Ip"));
        assertThat(ipv6(filter, "2001:db8:1:2::1")).isEqualTo(200);
        assertThat(ipv6(filter, "2001:db8:1:2:aaaa:bbbb:cccc:dddd")).isEqualTo(429);
        assertThat(ipv6(filter, "2001:db8:1:3::1")).isEqualTo(200);
    }

    private static int ipv6(PublicRateLimitFilter filter, String address) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/login");
        request.addHeader("X-Ip", address);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }

    @Test
    void aSharedAddressIsNotBlockedByGoodCodesButGuessingIs() throws Exception {
        PublicRateLimitFilter filter = new PublicRateLimitFilter(
                new RateLimitProperties(true, 9, 9, 1, 9, 9, 9, 2), new ClientAddress(""));
        for (int i = 0; i < 5; i++) assertThat(byCode(filter, "GET", "/demandes/code/MS-BON", 200)).isEqualTo(200);
        assertThat(byCode(filter, "GET", "/demandes/code/MS-FAUX1", 404)).isEqualTo(404);
        assertThat(byCode(filter, "POST", "/paiements/checkout/MS-FAUX2", 404)).isEqualTo(404);
        assertThat(byCode(filter, "GET", "/demandes/code/MS-FAUX3", 404)).isEqualTo(429);
        assertThat(byCode(filter, "POST", "/paiements/checkout/MS-FAUX4", 404)).isEqualTo(429);
    }

    @Test
    void readingThePublicPagesDoesNotBlockTheReturnFromPayment() throws Exception {
        PublicRateLimitFilter filter = new PublicRateLimitFilter(
                new RateLimitProperties(true, 9, 9, 1, 9, 9, 3, 9), new ClientAddress(""));
        for (int i = 0; i < 9; i++) assertThat(byCode(filter, "GET", "/paroisses/public", 200)).isEqualTo(200);
        assertThat(byCode(filter, "POST", "/paiements/retour/resoudre", 200)).isEqualTo(200);
    }

    private static int byCode(PublicRateLimitFilter filter, String method, String path, int answer) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest(method, path), response,
                (req, res) -> ((MockHttpServletResponse) res).setStatus(answer));
        return response.getStatus();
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
