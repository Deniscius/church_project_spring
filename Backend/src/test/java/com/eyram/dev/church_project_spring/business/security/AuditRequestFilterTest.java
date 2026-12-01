package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.audit.SecurityAuditRecorder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.mock.web.*;
import org.springframework.web.servlet.HandlerMapping;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuditRequestFilterTest {
    @AfterEach void cleanup() { MDC.clear(); }
    @Test void denialUsesGeneratedCorrelationAndRoutePatternWithoutSecretUrl() throws Exception {
        var recorder=mock(SecurityAuditRecorder.class);
        var request=new MockHttpServletRequest("GET","/demandes/private-tracking-token");
        request.addHeader("X-Request-ID","attacker-input");
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,"/demandes/{code}");
        var response=new MockHttpServletResponse();
        new AuditRequestFilter(recorder,new SimpleMeterRegistry()).doFilter(request,response,
                (req,res)->((jakarta.servlet.http.HttpServletResponse)res).setStatus(403));
        var id=ArgumentCaptor.forClass(UUID.class);
        verify(recorder).denied(eq(403),eq("GET"),eq("/demandes/{code}"),id.capture());
        assertThat(response.getHeader("X-Request-ID")).isEqualTo(id.getValue().toString());
        assertThat(MDC.get("requestId")).isNull();
    }
    @Test void auditFailurePreservesDenialAndRaisesMetric() throws Exception {
        var recorder=mock(SecurityAuditRecorder.class);
        doThrow(new IllegalStateException("do not log this payload")).when(recorder).denied(anyInt(),anyString(),anyString(),any());
        var meters=new SimpleMeterRegistry();
        var response=new MockHttpServletResponse();
        MDC.put("requestId","outer-context");
        new AuditRequestFilter(recorder,meters).doFilter(new MockHttpServletRequest("GET","/private"),response,
                (req,res)->((jakarta.servlet.http.HttpServletResponse)res).setStatus(401));
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(meters.counter("audit.write.failures").count()).isEqualTo(1);
        assertThat(MDC.get("requestId")).isEqualTo("outer-context");
    }
}
