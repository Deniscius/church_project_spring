package com.eyram.dev.church_project_spring.business.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfigurationSource;
import static org.assertj.core.api.Assertions.*;

class CorsConfigTest {
    @Test void additionalProductionOriginPreservesExistingRulesAndRejectsOtherSites() {
        new ApplicationContextRunner().withUserConfiguration(CorsConfig.class)
                .withPropertyValues("app.cors.allowed-origins=https://previous.example.test",
                        "app.cors.additional-origins=https://church-project-spring.vercel.app",
                        "app.cors.allowed-origin-patterns=https://preview-*.example.test")
                .run(context->{
                    var cors=context.getBean(CorsConfigurationSource.class)
                            .getCorsConfiguration(new MockHttpServletRequest("OPTIONS","/auth/login"));
                    assertThat(cors).isNotNull();
                    assertThat(cors.checkOrigin("https://previous.example.test")).isEqualTo("https://previous.example.test");
                    assertThat(cors.checkOrigin("https://church-project-spring.vercel.app")).isEqualTo("https://church-project-spring.vercel.app");
                    assertThat(cors.checkOrigin("https://preview-ci.example.test")).isEqualTo("https://preview-ci.example.test");
                    assertThat(cors.checkOrigin("https://unapproved.example.test")).isNull();
                    assertThat(cors.getAllowCredentials()).isTrue();
                });
    }
}
