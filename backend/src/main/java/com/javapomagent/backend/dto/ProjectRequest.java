package com.javapomagent.backend.dto;

import lombok.Data;

@Data
public class ProjectRequest {
    private String repoUrl;
    private String targetSpringBootVersion;
    private String githubToken;
}
