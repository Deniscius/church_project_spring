package com.eyram.dev.church_project_spring.notifications.internal;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class NotificationSchedulingConfiguration {
    @Bean(name = "mailOutboxScheduler")
    public org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler mailOutboxScheduler() {
        var scheduler = new org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("mail-outbox-");
        return scheduler;
    }

}
