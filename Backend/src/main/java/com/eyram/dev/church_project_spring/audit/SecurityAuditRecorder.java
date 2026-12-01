package com.eyram.dev.church_project_spring.audit;

import com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope
@RequiredArgsConstructor
public class SecurityAuditRecorder {
    private final AdministrativeAuditService audit;
    /** Independent of a business rollback; never record credentials, raw URLs, bodies or token values. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void denied(int status, String method, String route, UUID request) {
        audit.record(status == 401 ? "AUTHENTICATION_FAILED" : "ACCESS_DENIED", "HTTP", request,
                null, "httpStatus=" + status + "; method=" + method + "; route=" + route);
    }
}
