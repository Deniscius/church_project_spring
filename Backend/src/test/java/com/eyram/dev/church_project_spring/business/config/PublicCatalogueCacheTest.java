package com.eyram.dev.church_project_spring.business.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class PublicCatalogueCacheTest {
    private final PublicCatalogueCache cache = new PublicCatalogueCache(30);
    private final AtomicInteger reads = new AtomicInteger();

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void visitorsShareOneReadUntilTheParishChangesSomething() throws Exception {
        assertThat(call("GET", "/doyennes", 200)).isEqualTo("lecture 1");
        assertThat(call("GET", "/doyennes", 200)).isEqualTo("lecture 1");
        staff();
        assertThat(call("GET", "/doyennes", 200)).isEqualTo("lecture 2");
        call("PUT", "/doyennes/1", 200);
        SecurityContextHolder.clearContext();
        assertThat(call("GET", "/doyennes", 200)).isEqualTo("lecture 4");
    }

    @Test
    void privatePagesErrorsAndRequestsAreNeverKept() throws Exception {
        for (String path : List.of("/demandes/code/MS-ABCDEF", "/facture/code-suivie/MS-ABCDEF", "/auth/me")) {
            assertThat(call("GET", path, 200)).isNotEqualTo(call("GET", path, 200));
        }
        assertThat(call("GET", "/type-paiement", 500)).isNotEqualTo(call("GET", "/type-paiement", 500));
        String kept = call("GET", "/type-paiement", 200);
        call("POST", "/demandes", 201);
        assertThat(call("GET", "/type-paiement", 200)).isEqualTo(kept);
    }

    private void staff() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("secretaire", null, List.of()));
    }

    private String call(String method, String path, int status) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        cache.doFilter(new MockHttpServletRequest(method, path), response, (req, res) -> {
            ((jakarta.servlet.http.HttpServletResponse) res).setStatus(status);
            res.getWriter().write("lecture " + reads.incrementAndGet());
        });
        return response.getContentAsString();
    }
}
