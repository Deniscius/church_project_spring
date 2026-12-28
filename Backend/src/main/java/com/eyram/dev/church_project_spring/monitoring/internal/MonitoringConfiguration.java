package com.eyram.dev.church_project_spring.monitoring.internal;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
class MonitoringConfiguration {
    /** Séparé des autres tâches : une tâche bloquée ne doit pas arrêter la surveillance. */
    @Bean(name = "monitoringScheduler")
    ThreadPoolTaskScheduler monitoringScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2); // Une écriture en attente ne doit pas retarder les mesures.
        scheduler.setThreadNamePrefix("monitoring-");
        return scheduler;
    }
}
