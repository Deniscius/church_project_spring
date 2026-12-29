package com.eyram.dev.church_project_spring.business.config;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.data.repository.Repository;
import org.springframework.stereotype.Component;

/**
 * En ligne, les accès à la base ne sont préparés qu'à leur premier usage : le serveur répond plus tôt au réveil.
 * Ce travail continue ici en arrière-plan, pour que le premier dépôt de la journée ne l'attende pas.
 */
@Component
public class StartupWarmup {
    private static final Logger log = LoggerFactory.getLogger(StartupWarmup.class);

    @EventListener
    public void prepare(ApplicationReadyEvent event) {
        ConfigurableApplicationContext context = event.getApplicationContext();
        Thread worker = new Thread(() -> {
            for (String name : List.of(context.getBeanNamesForType(Repository.class, true, false))) {
                if (!context.isActive()) return;
                try {
                    context.getBean(name);
                } catch (RuntimeException failure) {
                    if (context.isActive()) log.error("Accès à la base impossible à préparer : {}", name, failure);
                }
            }
        }, "startup-warmup");
        worker.setDaemon(true);
        worker.setPriority(Thread.MIN_PRIORITY);
        worker.start();
    }
}
