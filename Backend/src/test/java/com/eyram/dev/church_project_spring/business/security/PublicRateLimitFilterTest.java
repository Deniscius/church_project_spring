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
        PublicRateLimitFilter filter = new PublicRateLimitFilter(new RateLimitProperties(true, 1, 1, 1, 1, 1));
        MockHttpServletResponse response = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            response = new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("GET", "/paroisses/public"), response, new MockFilterChain());
        }

        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(new String(response.getContentAsByteArray(), StandardCharsets.UTF_8))
                .contains("Trop de requêtes. Réessayez dans une minute.");
    }
}
