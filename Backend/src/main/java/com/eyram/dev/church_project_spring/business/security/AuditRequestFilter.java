package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.audit.SecurityAuditRecorder;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.slf4j.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;
import java.io.IOException;
import java.util.UUID;

/** Installed inside the security chain, around the rate/CSRF/JWT/authorization filters. */
public class AuditRequestFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(AuditRequestFilter.class);
    private final SecurityAuditRecorder recorder;
    private final MeterRegistry meters;
    public AuditRequestFilter(SecurityAuditRecorder recorder, MeterRegistry meters) {
        this.recorder = recorder; this.meters = meters;
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        UUID id = UUID.randomUUID(); // Do not trust a client supplied correlation identifier.
        String previous = MDC.get("requestId");
        MDC.put("requestId", id.toString());
        response.setHeader("X-Request-ID", id.toString());
        try { chain.doFilter(request, response); }
        finally {
            try {
                if (response.getStatus() == 401 || response.getStatus() == 403) {
                    Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                    recorder.denied(response.getStatus(), request.getMethod(),
                            pattern instanceof String route ? route : "UNRESOLVED", id);
                }
            } catch (RuntimeException unavailable) {
                // Preserve the denial, make persistence failure visible, do not log request data.
                meters.counter("audit.write.failures").increment();
                log.error("Security audit persistence failed: requestId={}, failureType={}",
                        id, unavailable.getClass().getSimpleName());
            } finally {
                if (previous == null) MDC.remove("requestId"); else MDC.put("requestId", previous);
            }
        }
    }
}
