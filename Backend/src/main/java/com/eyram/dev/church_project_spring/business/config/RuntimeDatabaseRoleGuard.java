package com.eyram.dev.church_project_spring.business.config;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class RuntimeDatabaseRoleGuard implements SmartInitializingSingleton {
    private final JdbcTemplate jdbc;
    private final boolean required;
    public RuntimeDatabaseRoleGuard(JdbcTemplate jdbc,
            @Value("${app.database.require-separated-role:false}") boolean required) {
        this.jdbc = jdbc; this.required = required;
    }
    @Override public void afterSingletonsInstantiated() {
        if (!required) return;
        Boolean unsafe = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM pg_roles r
                    WHERE r.rolname IN (current_user,session_user)
                    AND (r.rolsuper OR r.rolbypassrls OR r.rolcreaterole OR r.rolreplication OR r.rolcreatedb))
                    OR EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                        WHERE n.nspname='public' AND c.relkind IN ('r','p')
                        AND (pg_has_role(current_user,c.relowner,'MEMBER') OR pg_has_role(session_user,c.relowner,'MEMBER')))
                """, Boolean.class);
        if (!Boolean.FALSE.equals(unsafe)) {
            throw new IllegalStateException("Le rôle applicatif doit être distinct du propriétaire des tables, sans SUPERUSER, BYPASSRLS ni CREATEROLE. Configurer les identifiants Flyway séparément.");
        }
    }
}
