package com.eyram.dev.church_project_spring.business.config;

import com.eyram.dev.church_project_spring.shared.PlatformDatabaseContext;
import com.eyram.dev.church_project_spring.shared.TenantContext;

import com.eyram.dev.church_project_spring.business.context.*;
import com.eyram.dev.church_project_spring.business.security.UserDetailsImpl;
import jakarta.persistence.EntityManager;
import org.hibernate.Session;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionDefinition;
import java.sql.SQLException;

/** SET LOCAL on the actual transactional connection: works with JPA, JDBC, pool reuse and REQUIRES_NEW. */
public class TenantJpaDialect extends HibernateJpaDialect {
    @Override
    public Object beginTransaction(EntityManager manager, TransactionDefinition definition) throws SQLException {
        Object data = super.beginTransaction(manager, definition);
        Long tenant = TenantContext.getCurrentTenant();
        boolean platform = false;
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (tenant == null) {
            if (PlatformDatabaseContext.isAllowed()) platform = true;
            else if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof UserDetailsImpl user) {
                platform = user.isGlobal();
                if (!platform) tenant = user.getTenantId();
            }
        }
        String actorValue = auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof UserDetailsImpl user
                ? user.getPublicId().toString() : "";
        String tenantValue = tenant == null ? "" : tenant.toString();
        String platformValue = platform ? "true" : "false";
        manager.unwrap(Session.class).doWork(connection -> {
            try (var statement = connection.prepareStatement(
                    "SELECT set_config('app.tenant_id', ?, true), set_config('app.platform_access', ?, true), set_config('app.actor_id', ?, true), set_config('app.request_id', ?, true)")) {
                statement.setString(1, tenantValue);
                statement.setString(2, platformValue);
                statement.setString(3, actorValue);
                statement.setString(4, java.util.Objects.toString(org.slf4j.MDC.get("requestId"), ""));
                statement.execute();
            }
        });
        return data;
    }
}
