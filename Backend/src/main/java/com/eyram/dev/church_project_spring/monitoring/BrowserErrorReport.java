package com.eyram.dev.church_project_spring.monitoring;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BrowserErrorReport(
        @NotBlank @Size(max = 80) String type,
        @Size(max = 1000) String message,
        @Size(max = 300) String page,
        @Size(max = 4000) String stack) {}
