package com.eyram.dev.church_project_spring.business.context;

import com.eyram.dev.church_project_spring.shared.PlatformDatabaseContext;
import com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PlatformDatabaseScopeAspect {
    @Around("@within(com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope) || "
            + "@annotation(com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope)")
    public Object scoped(ProceedingJoinPoint point) throws Throwable {
        // Supplier cannot declare checked exceptions; preserve the original throwable.
        Throwable[] failure = new Throwable[1];
        Object result = PlatformDatabaseContext.run(() -> {
            try { return point.proceed(); }
            catch (Throwable t) { failure[0] = t; return null; }
        });
        if (failure[0] != null) throw failure[0];
        return result;
    }
}
