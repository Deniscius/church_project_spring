package com.eyram.dev.church_project_spring;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.core.Ordered;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@org.springframework.modulith.Modulith(systemName = "Missanye")
@SpringBootApplication
@EntityScan(basePackages = "com.eyram.dev.church_project_spring")
@EnableJpaAuditing
@EnableScheduling
@EnableTransactionManagement(order = Ordered.HIGHEST_PRECEDENCE + 1)

public class ChurchProjectSpringApplication {

    public static void main(String[] args) {
        com.eyram.dev.church_project_spring.business.BusinessBootstrap.prepareEnvironment();
        SpringApplication.run(ChurchProjectSpringApplication.class, args);
    }
}
