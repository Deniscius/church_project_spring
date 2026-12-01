package com.eyram.dev.church_project_spring.business;

/** Process bootstrap facade; keep framework configuration inside the business module. */
public final class BusinessBootstrap {
    private BusinessBootstrap() {}
    public static void prepareEnvironment() {
        com.eyram.dev.church_project_spring.business.config.LocalDotEnvLoader.loadIfPresent();
        com.eyram.dev.church_project_spring.business.config.DatabaseUrlBootstrap.applyIfPresent();
    }
}
