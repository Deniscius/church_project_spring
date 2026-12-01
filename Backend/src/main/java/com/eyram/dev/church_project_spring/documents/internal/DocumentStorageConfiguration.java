package com.eyram.dev.church_project_spring.documents.internal;

import com.eyram.dev.church_project_spring.documents.StorageProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(StorageProperties.class)
class DocumentStorageConfiguration {}
