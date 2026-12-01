package com.eyram.dev.church_project_spring.context;

import java.lang.annotation.*;

/** Trusted entry points only: public capability workflows and platform jobs. Never an HTTP parameter. */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface PlatformDatabaseScope {}
