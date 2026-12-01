package com.eyram.dev.church_project_spring.business.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
public class TransactionConfig {

    @Bean
    public TenantJpaDialect tenantJpaDialect() { return new TenantJpaDialect(); }

    @Bean
    public org.springframework.orm.jpa.JpaTransactionManager transactionManager(jakarta.persistence.EntityManagerFactory factory, TenantJpaDialect dialect) {
        return new org.springframework.orm.jpa.JpaTransactionManager(factory) {
            @Override public void afterPropertiesSet() {
                // The superclass copies the factory dialect during initialization.
                super.afterPropertiesSet();
                setJpaDialect(dialect);
            }
        };
    }

    @Bean
    public TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
        return new TransactionTemplate(transactionManager);
    }
}
