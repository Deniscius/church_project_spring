package com.eyram.dev.church_project_spring.business.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@Configuration
@EnableConfigurationProperties({
        AdminSeedProperties.class,
        JwtProperties.class,
        com.eyram.dev.church_project_spring.business.config.SasPayProperties.class,
        PlatformBillingProperties.class,
        TenantCatalogProperties.class,
        DemandePaymentProperties.class,
        RateLimitProperties.class
})
class BusinessPropertiesConfiguration {}
